# Claude runner

The headless Claude Code CLI behind the meal photo estimate
(`docs/MEAL_PHOTO_ESTIMATE.md`) and the settings suggestions
(`docs/SETTINGS_AI_SUGGESTIONS.md`) runs in a container of its own,
`claude-runner`, not in the api. The api image carries no CLI and no token.

```
api --HTTP + shared secret, network "claude" (internal)--> claude-runner
claude-runner --spawns--> claude -p ... --network "claude-egress"--> Anthropic
```

## Why a separate container

- **The token lives only there.** `CLAUDE_CODE_OAUTH_TOKEN` is passed to the
  runner alone. The internet-facing api never sees it.
- **The CLI sees no server secret.** It reads untrusted content (text in a
  photo), and a prompt injected that way runs next to whatever the container
  holds. The runner holds no `config.ini`, no JWT keys, no database
  credentials and no volume at all; everything a run needs comes in the
  request body.
- **The tools are fixed in the runner.** The api chooses the prompt, never the
  flags. Even a compromised api cannot give the CLI a shell or a file tool to
  read the token with.

## Hardening

What the CLI can do:

- Tools: none (`--tools ""`) unless the request says `"web_search": true`
  (the meal estimate), then `--tools WebSearch` (the CLI adds `StructuredOutput` for
  `--json-schema`), `--allowedTools WebSearch`, and `--disallowedTools` names
  Bash, Edit, MultiEdit, Write, Read, NotebookEdit, Glob, Grep, LS, WebFetch,
  Task, Agent, TodoWrite, KillShell and BashOutput explicitly. No WebFetch
  means no request to an internal address either. Web search runs on
  Anthropic's side.
- `--strict-mcp-config` with no MCP config (no MCP servers),
  `--setting-sources ""` (no settings files), `--no-session-persistence`,
  `--permission-mode dontAsk` and `--permission-prompts none` (anything not
  allowed is denied, nobody is asked), `--disable-slash-commands` (no skills,
  no commands from text that starts with `/`).
- stdin is never passed through. stream-json stdin also takes control
  requests, and one of them (`mcp_set_servers`) starts an MCP server, that is
  any command, despite `--strict-mcp-config` (checked with CLI 2.1.337).
  `message.mjs` rebuilds the message from `text` blocks and base64 `image`
  blocks only (at most 12) and answers `400` to anything else.
- At most 4 runs at once (`503` beyond): a meal estimate's three plus one
  chat, settings review or product check. The CLI runs in
  its own process group, which is killed as a whole.
- The CLI's environment is a short allowlist (`cli.mjs`): PATH, HOME, the
  token and two switches. It never sees the runner secret.

What the container can do (`docker-compose.yml`):

- Runs as the unprivileged `node` user, `cap_drop: [ALL]`,
  `no-new-privileges`, Docker's default seccomp profile, no docker socket.
- `read_only: true`; only `/tmp` and `/home/node` (the CLI's config and
  cache) are small tmpfs mounts, gone on every restart.
- `pids_limit: 256`, `mem_limit: 2g`, `cpus: 2.0`.
- Networks: `claude` (`internal: true`, shared with the api only, no
  internet) and `claude-egress` (the runner alone, the way out to the
  internet). It is on no network with Postgres, the predictor, the panel or
  the proxy, so it cannot resolve or reach them. No port is published.
- `init: true`: tini as PID 1 reaps whatever a killed CLI leaves behind.

Checked locally with the compose file: root filesystem read-only, `CapEff`
and `CapBnd` zero, seccomp on, `postgres`, `predictor` and `panel` do not
resolve and Postgres's IP times out, `api.anthropic.com` answers, the runner is
unreachable from the `data` network, requests without the secret get `401`,
and the CLI lists only `StructuredOutput` and `WebSearch`. The one thing not
verifiable on the development machine was `no-new-privileges`: there every
container fails with `exec ...: operation not permitted` under it, a quirk of
that host's kernel. If the runner restarts in a loop on the server with that
message, that option is the cause.

## Optional: no private egress

The CLI has no tool that opens a URL, so the runner never fetches an address
it is given. To also keep a compromised runner off the LAN and the cloud
metadata service, drop its private traffic on the host (`DOCKER-USER` chain,
the runner's egress subnet from `docker network inspect insulink_claude-egress`):

```
iptables -I DOCKER-USER -s <subnet> -d 10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,169.254.0.0/16 -j DROP
```

## Shared secret

The runner answers `POST /run` only with `Authorization: Bearer <secret>`.
The secret is `CLAUDE_RUNNER_SECRET` in `.env`; compose passes it to both the
api and the runner. Generate it once on the server:

```
echo "CLAUDE_RUNNER_SECRET=$(openssl rand -hex 32)" >> .env
```

Without a secret of at least 32 characters the runner refuses every run (and
says so in its log), so estimates and suggestions answer as unavailable. The
api reads `[claude] runner_secret` from `config.ini` first and falls back to the
environment, so the `.env` line is all it needs.

## Contract

`POST /run` with a JSON body of at most 20 MB, every field required:

```json
{ "model": "opus", "fallback_model": "sonnet",
  "json_schema": "<schema as text>", "system_prompt": "<prompt>",
  "message": { "type": "user", "message": { "role": "user", "content": [ ... ] } } }
```

The runner starts

```
claude -p --input-format stream-json --output-format stream-json --verbose \
  --include-partial-messages \
  --tools WebSearch --allowedTools WebSearch --disallowedTools=Bash,Edit,... \
  --strict-mcp-config --setting-sources "" --no-session-persistence \
  --model=<model> --fallback-model=<fallback_model> --json-schema=<json_schema> \
  --system-prompt=<system_prompt>
```

writes `message` as one line to its stdin and answers `200` at once, then
streams the CLI's stdout as the body (`application/x-ndjson`) until the CLI
exits. Each value is glued to its flag with `=`, so a value that starts with
`--` stays a value and never becomes a flag. stderr is discarded.

- `401` no or a wrong secret, or none configured.
- `400` the body is not a JSON object with all five fields.
- `503` four runs are going already.
- `413` the body is larger than 20 MB (the api sends at most 11 MB of photos,
  about 15 MB in base64).
- `GET /health` answers `200` without a secret, for the compose healthcheck.

A CLI that cannot start ends the stream empty, which the api reports as no
answer.

## Stopping a run

The runner kills the CLI (`SIGKILL`) when the caller hangs up and after 120 s.
The api uses the first for its cancel and its own 120 s timeout: it closes the
reply stream, and the HTTP/1.1 connection closes with it. Killing the CLI also
ends the model's stream on Anthropic's side, so a cancelled run stops spending
the subscription's tokens.

## Image and publishing

- `claude-runner/server.mjs` (HTTP, secret, limits) and `claude-runner/cli.mjs`
  (flags, environment, process), Node built-ins only. `claude-runner/Dockerfile`
  fetches the CLI with the official installer in a first stage and keeps only
  its binary; the final image has no curl.
- `ghcr.io/insulink-app/insulink-claude-runner:latest` (plus `sha-<commit>`),
  built by `.github/workflows/claude-runner.yml`: on a push to `main` that
  touches `claude-runner/` or the workflow, every Monday (so the CLI the
  installer fetches stays current), and by hand (`workflow_dispatch`). Pull
  requests touching the runner only build it. The Node base image is pinned by
  digest and the CLI comes from the installer's `latest` channel
  (`--build-arg CLAUDE_CODE_VERSION=x.y.z` pins one), checked against the
  installer's SHA-256 manifest. Dependabot keeps the Node base image current.
- The api asks for the aliases `opus` and `sonnet`, never a full model id, and
  the CLI in the image resolves them. So the newest Opus answers from the first
  image built after the CLI release that moves the alias, at the latest the
  Monday after. The `stable` channel trails `latest` by several releases: on
  2026-12-25 its 2.1.352 still resolved `opus` to Opus 5.5 while 2.1.358 gave
  Opus 5.6.
- The package appears on GHCR only after the first publish, that is once this
  change is merged to `main`. GHCR creates it private; make it public
  (package settings) or `docker login ghcr.io` on the server.
- The deploy timer pulls it like the api (`docs/AUTO_DEPLOY.md`).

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
docker run --rm -p 127.0.0.1:8090:8090 -e CLAUDE_RUNNER_SECRET=<32+ chars> \
  -e CLAUDE_CODE_OAUTH_TOKEN=... claude-runner
```

and set `runner_url = http://localhost:8090` and `runner_secret` under
`[claude]` in `configurations/config.ini` for `./gradlew bootRun`.
