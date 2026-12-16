# AI data chat

`POST /v1/ai/chat` answers a question about the user's own data with the model
on the claude-runner (`docs/CLAUDE_RUNNER.md`), the same plumbing as the
settings review (`docs/SETTINGS_AI_SUGGESTIONS.md`). It is **informational
only**: the system prompt forbids dosing or therapy changes on the model's word
and points to the diabetes team. Insulink is not a medical device.

The api stores nothing. The app keeps the conversation in memory for as long as
its chat page is open and sends it again with every question; the runner takes
one message, so `DataChatPrompt` passes the turns as a JSON transcript, then
the data.

## Request

Authenticated like every app endpoint, at most 512 KB of JSON:

```json
{ "locale": "de",
  "messages": [ { "role": "user", "text": "How were my nights last month?" },
                { "role": "assistant", "text": "..." },
                { "role": "user", "text": "And with sport?" } ],
  "data": { "...": "daily aggregates over the whole history, recent detail, settings" } }
```

`messages` holds 1 to 40 turns, `role` `user` or `assistant`, `text` 1 to 4000
characters, the last turn from the user. The inner shape of `data` belongs to
the app; the api only checks it is an object. `locale` other than `de` reads as
`en`.

## Response

```json
{ "success": true, "answer": "..." }
```

The answer is plain text, cut to 8000 characters.

Errors: `1800` a body over 512 KB, not JSON, without a `data` object or with a
malformed conversation; `1801` no answer came back (runner unreachable, token
expired, usage limit, timeout after 120 s, queue full); `1802` the day's 30
answers are used up.

## Limits

Answers run one at a time with at most 3 waiting (`DataChatter`), and 30 per
user per rolling day (`DataChatLimit`, the same in-memory counter as the
settings review, `ClaudeDailyLimit`). The runner itself takes 4 runs at once and
a meal estimate fills three, so a chat answer that coincides with both a meal
estimate and a settings review fails with `1801`.
