# Claude runner

The headless Claude Code CLI behind the meal photo estimate
(`docs/MEAL_PHOTO_ESTIMATE.md`) runs in a container of its own,
`claude-runner`, not in the api. The api image carries no CLI and no token.

```
api --HTTP, network "claude"--> claude-runner --spawns--> claude -p ... --> Anthropic
```

## Why a separate container

- **The token lives only there.** `CLAUDE_CODE_OAUTH_TOKEN` is passed to the
  runner alone. The internet-facing api never sees it.
- **The CLI sees no server secret.** It reads untrusted photo content, and a
  prompt injected through text in a photo runs next to whatever the container
  holds. The runner holds no `config.ini`, no JWT keys and no database
  credentials, and it is on no network but its own with the api, so it
  cannot reach Postgres or the predictor either.
- **The tools are fixed in the runner.** The api chooses the prompt, never the
  flags. Even a compromised api cannot give the CLI a shell or a file tool to
  read the token with.

## Contract

`POST /run` with a JSON body, every field required:

```json
{ "model": "opus", "fallback_model": "sonnet",
  "json_schema": "<schema as text>", "system_prompt": "<prompt>",
  "message": { "type": "user", "message": { "role": "user", "content": [ ... ] } } }
```

The runner starts

```
claude -p --input-format stream-json --output-format stream-json --verbose \
  --include-partial-messages \
  --tools WebSearch --allowedTools WebSearch --strict-mcp-config --setting-sources "" --no-session-persistence \
  --model=<model> --fallback-model=<fallback_model> --json-schema=<json_schema> \
  --system-prompt=<system_prompt>
```

writes `message` as one line to its stdin and answers `200` at once, then
streams the CLI's stdout as the body (`application/x-ndjson`) until the CLI
exits. Each value is glued to its flag with `=`, so a value that starts with
`--` stays a value and never becomes a flag. stderr is discarded.

- `400` the body is not a JSON object with all five fields.
- `413` the body is larger than 8 MB (two 2 MB photos in base64 are about 5.5 MB).
- `GET /health` answers `200`, for the compose healthcheck.

A CLI that cannot start ends the stream empty, which the api reports as no
estimate (`1601`), as before.

## Stopping a run

The runner kills the CLI (`SIGKILL`) when the caller hangs up and after 120 s.
The api uses the first for both its cancel and its own 120 s timeout: it
closes the reply stream (`MealEstimateRun.stop`), and the HTTP/1.1 connection
closes with it. Killing the CLI also ends the model's stream on Anthropic's
side, so a cancelled run stops spending the subscription's tokens.

## The container

- `claude-runner/server.mjs`, Node's built-in `http` and `child_process`, no
  dependencies. `claude-runner/Dockerfile` installs the CLI with the official
  installer as the unprivileged `node` user; the server runs as that user.
- Compose: no published port, network `claude` only, `cap_drop: [ALL]`,
  `no-new-privileges`, and `init: true` so whatever a killed CLI leaves behind
  is reaped. The api reaches it at `http://claude-runner:8090`, set as
  `runner_url` in the `[claude]` section of `config.ini`; without that line the
  api uses exactly this default.
- Runs one at a time: the api queues estimates (`MealPhotoEstimator`).
- Image: `ghcr.io/insulink-app/insulink-claude-runner:latest`, built by
  `.github/workflows/claude-runner.yml` on every push to `main` so the CLI stays
  current, and pulled by the deploy timer like the api (`docs/AUTO_DEPLOY.md`).

## Sign-in token

The CLI uses a Claude subscription through a long-lived OAuth token:

1. On any machine with a browser: `claude setup-token`, sign in, copy the token.
2. On the server, next to `docker-compose.yml`, put it in `.env` (not committed):
   ```
   CLAUDE_CODE_OAUTH_TOKEN=sk-ant-oat01-...
   ```
3. `docker compose up -d claude-runner`.

The token lasts about a year. When estimates start failing with `1601`, run step
1 again, replace the line in `.env`, then `docker compose up -d claude-runner`.

A subscription is meant for personal use. A deployment that serves other people
should use an API key (`ANTHROPIC_API_KEY`) instead; pass it to the runner in
compose the same way and the CLI picks it up.

## Running it locally

```
docker build -t claude-runner claude-runner
docker run --rm -p 127.0.0.1:8090:8090 -e CLAUDE_CODE_OAUTH_TOKEN=... claude-runner
```

and set `runner_url = http://localhost:8090` under `[claude]` in
`configurations/config.ini` for `./gradlew bootRun`.
