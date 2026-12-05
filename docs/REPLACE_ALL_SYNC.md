# Replace-all syncs

The app keeps its meals, drinks, food products and health days itself and
pushes each collection whole (`/nutrition/*/sync/`, the health day sync).
`UserCollection.replace` stores such a push as one bulk delete of the user's
rows followed by an insert of every pushed row.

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

## Meals: only the span the push covers

The app keeps only its newest 200 meals and trims the rest on the next logged
meal. A replace-all push of that list deleted every older meal on the account.
A meal sync therefore deletes only from the oldest pushed meal on
(`MealRepository.deleteOfUserSince`) and keeps everything older. An empty push
deletes nothing, so a phone that lost its log cannot wipe the account's.

Cost: deleting the very oldest meal the phone holds does not reach the account
(it lies outside the next push's span) and comes back on the next pull, and
deleting the last remaining meal does not reach it either.
