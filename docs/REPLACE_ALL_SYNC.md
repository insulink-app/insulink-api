# Replace-all syncs

The app keeps its meals, drinks and food products itself and pushes each
collection whole (`/nutrition/*/sync/`). `UserCollection.replace` stores such
a push as one bulk delete of the user's rows followed by an insert of every
pushed row. Health days used to be stored the same way; see below for why they
no longer are.

## Overlapping pushes doubled a collection

Two pushes of the same collection overlap routinely: the app pushes the meal
log from its UI isolate and from the foreground service (split bolus parts, a
bolus given from a notification), and its 3 s debounce can fire while the
previous push is still on its way. Interleaved, the second push's delete ran
before the first push's rows had landed, so both sets of rows stayed and the
collection was stored twice.

It did not heal. The app pulls on every cold start and nutrition tab visit and
replaces its own log with the account's, so from then on it pushed the doubled
list itself, and the next overlap doubled it again.

## The guards

- `ReplaceQueue` runs the replaces of one user's collection strictly one after
  the other. A failed replace does not block the next one. The queue lives in
  the process, which holds for the single API instance the compose file runs;
  a second instance behind a load balancer would need a database lock instead.
- `MealCopies` cleans a meal list on both `find` and `sync`. An exact copy
  (same time and every value) is always a leftover, because the app never logs
  one meal twice, so it is dropped. Two versions at the same time are kept,
  with one provable exception: a pump meal logged with no bolus next to the same
  meal with the bolus the pod then confirmed, while `pump_deliveries` holds a
  confirmed `bolus` of exactly that size within 10 minutes after the meal. That
  pair is what the app writes when `BolusDispatcher` records the dose onto its
  meal, so the version without it is outdated. Every other conflict stays for
  the user to judge.
- Because `find` reads back clean, the app adopts the clean list on its next
  pull and pushes it from then on, which also cleans the stored rows. Until
  that push the duplicate rows stay in the table (anything reading
  `nutrition_meals` directly still sees them).

## Meals: only what the push names

The app keeps only its newest 200 meals. A replace-all push of that list
deleted every older meal on the account. Current app builds therefore send
`removed`, the log times of meals deleted on the phone that the account has
not confirmed yet, next to `meals`. With `removed` present the sync deletes
exactly the meals at the pushed times and the removed times
(`MealRepository.deleteOfUserAtTimes`) and inserts the pushed ones. Nothing
else is touched, so neither the cap nor a stale second device can delete
history, while deleting any meal, the oldest or the last one included, still
reaches the account. The app drops the keys once a push carrying them is
accepted, and leaves them out of a pull so a deletion cannot merge back.

Older app builds send no `removed`: their sync deletes only from the oldest
pushed meal on (`deleteOfUserSince`), and an empty push deletes nothing. For
them deleting the very oldest or last meal does not reach the account.

## Workouts and trainings

The app caps its logbook and its cardio trainings at 500 each (auto-detected
trainings reach that within months). Their syncs run through the same
`ReplaceQueue` and replace only the rows from the oldest pushed start on, so the
trimmed ones stay. Exercises and routines are not capped and stay replace-all,
queued as well.

## Health days: upsert, never delete

The app reads Health Connect for one month on each import and keeps every older
day it ever read. A fresh install therefore starts with one month, and if it
pushed before adopting the account's copy, replace-all deleted every older day:
the account lost exactly the history it was there to bring back. The app never
deletes a health day, so `/health/days/sync/` now upserts each pushed day by
`(user_id, date_key)` (`HealthDayRepository.upsert`, atomic in Postgres) and
leaves the days the push lacks alone. Overlapping pushes need no queue: each
row is written whole in one statement.

## Pulse samples: ranged reads

The intraday pulse curve has one row per minute, so it grows by about half a
million rows a year. `/health/pulse/find/` takes optional `from` and `to`
(epoch ms, inclusive): the app pulls only the window it keeps on the phone and
fetches an older day when the user opens it. Without both bounds it still
returns everything (the panel and older app builds). The sync compares a push
only with the stored rows in the span the push covers.

## Drinks and inventory

Drinks are capped at 500 on the phone, so their sync deletes only from the
oldest pushed drink on (`DrinkRepository.deleteOfUserSince`); an empty push
deletes nothing. The inventory sync runs through `ReplaceQueue` as well.

## Medications

The plan and the intake log are replaced whole, each through `UserCollection`.
A push that cannot be read completely is refused before anything is deleted, and
the app sends nothing before its first successful pull (`docs/MEDICATION.md`).

## Not transactional

Delete and inserts are separate async steps. A failure in between answers the
push with an error; the app keeps its ledger mark, merges on the next pull and
pushes again. With named meal replaces the phone always holds what was deleted,
so that retry restores it.
