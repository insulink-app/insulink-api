# Automation journal

The app's automation (loop) decides a basal rate every five minutes and keeps
only the newest 288 of those cycles, dropping them with the pod. The account
keeps every one.

## Tables

`loop_cycles`, unique on `(user_id, cycle_at)`: `cycle_at` (epoch ms),
`units_per_hour`, `scheduled_units_per_hour`, `reason` (the app's `LoopReason`
slug), `delivered` (false while the automation is off or the pod command
failed), `bound_by` (the `LoopBound` slug that held the rate, nullable), `mgdl`
and `trend_per_minute` (the glucose input, nullable), `iob_units`,
`micro_bolus_units`, `micro_bolus_bound_by` (nullable) and `activity` (the
`ActivityMode` slug).

`loop_stops`, unique on `(user_id, stopped_at)`: every time the automation
switched itself back to the basal schedule, with its `cause` (the app's
`PodLoopStop` slug).

Both are created by Hibernate (`hbm2ddl.auto=update`) and erased with the
account by `AccountEraser` like every table with a `user_id` column.

## Not an insulin source

The basal the automation programmed arrives as `basal_entries` and its micro
boluses as `pump_deliveries`. Reading `loop_cycles` as insulin on board counts
it twice.

## Endpoints

- `POST /insulin/loop/sync/` takes `{cycles: [...], stops: [...]}`. A cycle is
  the app's own storage form: `at, rate, schedule, reason, sent, bound?, mgdl?,
  trend?, iob, smb?, smb_bound?, activity?`; an absent `smb` is 0 and an absent
  `activity` is `normal`. A stop is `{at, cause}`. Answers
  `{stored_cycles, stored_stops}`, the rows that were new.
- `GET /insulin/loop/find/` returns `{cycles, stops}` oldest first in the same
  shape, for the app's account archive.

## Append only

`UnseenRows` looks up only the pushed times, inserts the ones not stored yet
and never updates or deletes, so a repeated push writes nothing. Two pushes
overlapping on the same new time make the second fail on the unique
constraint; the app keeps its mark and the next push finds the row stored.
At most 300 cycles and 100 stops are taken from one request, above the app's
batch of 100, so a success always covers the whole batch.
