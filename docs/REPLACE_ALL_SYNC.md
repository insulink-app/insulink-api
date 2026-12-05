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
- A meal sync drops exact copies (same time and every value, `Meal.content`).
  The app never logs one meal twice, so a copy is always a leftover, and the
  next push of an affected app clears what is already stored. Two meals at the
  same time that differ in a value are both kept: only the user can tell which
  one is right.
