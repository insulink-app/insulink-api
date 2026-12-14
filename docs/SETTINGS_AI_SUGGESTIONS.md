# Settings AI suggestions

`POST /v1/settings/ai_suggestions` asks the model on the claude-runner
(`docs/CLAUDE_RUNNER.md`) to review the user's therapy settings. It is
**advisory only**: the api never stores the request or the answer and never
changes a setting. The app shows the suggestions; the user decides with their
diabetes team. Insulink is not a medical device, and the system prompt tells the
model to say so in its summary.

## Request

Authenticated like every app endpoint (`Authorization: Bearer <JWT>`), at most
256 KB of JSON:

```json
{ "locale": "de",
  "settings": { "...": "basal, carb ratio, correction factor schedules (24 hourly values each), target range, insulin duration" },
  "stats": { "night": { "...": "mean glucose, tir/tbr/tar, lows, post-meal rise, correction outcomes, sample counts" },
             "morning": {}, "midday": {}, "evening": {} },
  "deterministic": { "...": "the app's own rule-based suggestions" },
  "raw": { "start_local": "...", "hourly_mgdl": [], "detail_start_local": "...",
           "glucose_step_min": 5, "glucose_mgdl": [], "meals": [] } }
```

The app computes everything; the api checks only that `settings` and `stats`
are objects and passes the four objects to the model as one JSON text. Their
inner shape belongs to the app. `locale` other than `de` reads as `en`;
`deterministic` and `raw` are optional. Everything covers the app's whole stored
history (up to 90 days); `raw` holds the last 30 days of glucose on a 5 minute
grid (`glucose_mgdl` from `detail_start_local`), older glucose as hourly means
(`hourly_mgdl` from `start_local`) and every meal (`minute` since
`start_local`, `carbs_g`, `bolus_u`), which keeps 90 days near 45 KB. Time blocks: night 0 to 6, morning 6 to 11,
midday 11 to 17, evening 17 to 24. Glucose in mg/dL, basal in U/h, carb ratio
in g per unit, correction factor in mg/dL per unit.

## Response

```json
{ "success": true,
  "summary": "...",
  "suggestions": [
    { "setting": "basal", "block": "night", "current": 0.8, "proposed": 0.7,
      "reason": "..." } ] }
```

`setting` is `basal`, `carb_ratio`, `correction_factor`, `target` or `other`;
`block` is `night`, `morning`, `midday`, `evening` or `null` (all day);
`current` and `proposed` are numbers or `null`.

Errors: `1700` a body over 256 KB, not JSON, or without `settings` and `stats`
objects; `1701` no review came back (runner unreachable, token expired, usage
limit, timeout after 120 s, queue full); `1702` the day's 5 reviews are used up.

## What the api checks

The model's answer passes `--json-schema`, and then `SettingsSuggestion`
mends it before it reaches the app:

- `proposed` is kept only when it lies within ±20 % of `current`. Further away,
  or without a `current`, it becomes `null` and the `reason` stays, so the user
  still learns what to look at but never sees a large jump as a number.
- `current` and `proposed` must be positive finite numbers, else `null`.
- An unknown `setting` becomes `other`, an unknown `block` `null`.
- A suggestion without a reason is dropped; at most 12 are returned. The
  summary is cut to 2000 characters, each reason to 1000.

`current` is the model's reading of the settings it was sent; the api does not
recompute it from the schedules, whose shape belongs to the app.

## How it runs

The same plumbing as the meal photo estimate: `SettingsSuggestionPrompt` builds
the runner request (model `opus`, fallback `sonnet`, schema, system prompt, the
ask in the user's language followed by the data), `ClaudeRunnerClient.complete`
waits for the whole output, and `ClaudeReply` reads `structured_output` from
the result line. The request is synchronous; the runner stops the CLI after
120 s, within Spring's 150 s async timeout and nginx's 150 s read timeout.
Reviews run one at a time on their own queue (`SettingsSuggester`); three more
may wait, a fourth answers `1701` at once.

The system prompt puts safety first (lows before highs), allows one change per
block of at most 10 to 20 %, asks for no suggestion where a block has too few
samples, compares with the app's rule-based suggestions, and treats all input
as data. The run has no tool at all: the request leaves `web_search` out, so
the runner starts the CLI with `--tools ""`.

## Rate limit

`SettingsSuggestionLimit`: 5 calls per user in a rolling 24 hours, counted
before the run, failed runs included, since each one costs the subscription.
The counts live in memory and start over with the api (one api instance).
