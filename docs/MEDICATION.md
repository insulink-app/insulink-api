# Medication

The account's copy of the app's medications (`medication/`,
`web/app/medication/MedicationController`). The app plans, reminds and logs;
the API only keeps what it is handed. Nothing here calculates with a dose or
gives advice, and none of it reaches the predictor.

## What is stored

- `medications`: one row per medication with the app's own id
  (`medication_id`), the name, whether it reminds, when it was entered and
  stopped, and its position in the list. `phases` holds the JSON array the app
  works with: per phase the first day (`from`, `yyyy-MM-dd`), the dose as free
  text and the minutes of the day. A changed dose is a new phase, so past days
  keep theirs.
- `medication_intakes`: one row per noted dose, named by medication id, the day
  in the user's local calendar and the minute of that day, with when it was
  noted and whether it was skipped. Planned doses are not stored: a planned
  dose without a row is open, not missed.

Day and minute are the user's wall clock, on purpose. 08:00 stays 08:00 across
a clock change or a journey; only `at`, `added_at` and `stopped_at` are epoch
milliseconds.

## Endpoints

- `GET /medication/find/` returns `medications` and `intakes`.
- `POST /medication/sync/` takes both lists and replaces both collections,
  each through `UserCollection` and so queued per user
  (`docs/REPLACE_ALL_SYNC.md`).

A push is read completely before anything is deleted. One that lacks a field,
carries a day that is no date or exceeds the size limits is refused whole,
because stored with defaults it would replace the account's copy with an
emptied one. The app keeps its mark and pushes again.

The app sends nothing before its first successful pull, so a fresh install
cannot replace the account's copy with a partial one.

## Known limit

Every push carries the whole intake log, a row per noted dose. That is a few
hundred rows a year. If it ever gets slow, replace only the days a push covers,
the way the drinks do.

Account deletion needs nothing extra: `AccountEraser` finds both tables by their
`user_id` column.
