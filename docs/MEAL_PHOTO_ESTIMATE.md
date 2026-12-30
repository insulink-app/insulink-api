# Meal photo estimate

`POST /v1/nutrition/estimate/` takes one to ten photos of a meal and answers
with Claude's estimate of the pictured portion: `name`, `grams`, `carbs`, `fat`, `protein`,
`kcal` (totals, not per 100 g), `items` (the same six fields for every food on
the plate; the totals are their sums), the `photo_id` of the stored photo, and
`revisions` of earlier meals (mostly empty, see Earlier meals and revisions).

```json
{ "images": ["<base64 JPEG>", "<base64 JPEG>", "..."],
  "language": "de", "run_id": "<app-chosen id>" }
```

`images` holds one to ten views of the same plate. A tap on the app's shutter
takes one photo; holding it records a short video and takes a still every
half second while it runs, up to ten, which the app sends (the video itself is
not uploaded). All go to the model in
one message. More than one view is
the single largest gain the literature reports for photo estimates: a view from
above gives the area, one at an angle the height of a heap, the slices in a
stack and the fill level of a glass. The prompt says every piece counts once, however many
photos show it, so a piece seen twice is not counted twice. An app that still
sends a single `image` is served as before. Only the first image is
stored; it is the one the meal log shows.

The app sends this body gzipped (`Content-Encoding: gzip`, `GzipRequestFilter`).
The JPEGs stay untouched; gzip only takes off what base64 adds, about 24 % of
the upload. Every reply offers it in `Accept-Encoding`, and an app that has not
seen the offer sends the body plain. The unpacked body may have 16 MB, the
proxy's limit for a plain one.

Errors: `1600` a photo is not a JPEG of at most 2 MB or there are more than ten or more than 11 MB together, `1601` no estimate came
back (runner unreachable, token expired, usage limit, timeout after 120 s), `1603` the
day's 30 kept estimates or 60 attempts are used up (a run that was called off or
failed has run the model too, `MealEstimateAttempts`), `1604` the app called the
run off or a newer photo of the same user replaced it (one estimate per user at
a time, `MealEstimateRuns.open`), `1605` the
subscription's usage limit refused the run, with `resets_at` (epoch ms) when it
frees up again. The CLI reports that in its stream as a `rate_limit_event`
whose `rate_limit_info.status` is `rejected` and `resetsAt` is epoch seconds;
`MealEstimateReply.limit()` reads it, and a limit without `resetsAt` answers
`1605` without `resets_at`. `run_id` is
optional; without it the run cannot be cancelled.

The estimate is a starting point. The app puts the carbohydrates into the bolus
calculator's editable carbs field, where the user checks them before the dose is
confirmed. The meal is logged with the estimate as an entry carrying `photo_id`.

## Absorption and split

Besides the foods, the model judges how fast the WHOLE meal reaches the blood
(`MealAbsorption`), returned as `absorption`:

```
"absorption": {"speed": "slow", "now_percent": 50, "over_minutes": 90,
               "reason": "Kebab meat and sauce delay the bread."}
```

`speed` is `fast`, `medium` or `slow`. `now_percent` is the share of the bolus
to give at once and `over_minutes` the time to spread the rest over, in the
steps the app's split controls offer (25/50/75 %, 30 to 120 min). Only a slow
meal is split: a fast or medium one always reads 100 % over 0 minutes, and so
does a slow one whose share or time the app could not set. The server enforces
that whatever the model wrote, because insulin held back for a meal that
arrives quickly comes after the peak. The prompt says the amount does not make
a meal slow; a split by carbohydrates alone once held back half the insulin
for a large plate of fried rice.

It is a suggestion for the split controls, shown with its reason, and the user
confirms or changes it before any dose. An estimate without a usable
`absorption` (an old stored one, a malformed answer) carries none, and the app
falls back to its own carbohydrate and fat limits. Stored on the photo as JSON
(`nutrition_meal_photos.absorption`, nullable).

## Earlier meals and revisions

People often eat the same meal again, and the server already holds both sides
of every photographed one: the raw estimate (`nutrition_meal_photos`) and the
meal as the user corrected and logged it (`nutrition_meals`, whose entries
carry the `photo_id`). `MealEstimateHistory` hands the model the newest ten of
the last 30 days as text, one line each:

```
m1 | 35 min ago, recent | Toast | estimated: Toast 4 pcs 100 g, 48 g carbs | logged 67 g carbs: Toast 140 g, 67 g carbs
```

Where logged differs from estimated the user corrected the estimate, and the
prompt says to take the logged piece weight and portion of the same food as
the anchor, over the typical portions. A logged total can differ from the sum
of its foods: the user typed over it, or the app corrected it after a revision
(below), which changes the total and leaves the foods as they were. The prompt
says the total is then the one to go by. The photo still decides what is on the
plate: an earlier meal never adds a food or a piece. Only text goes in, never
the earlier photos, which would multiply the tokens of all three runs. The
keys `m1` to `m10` stand for the meals, so the model copies no ids.

A line marked `recent` (logged within the last two hours, the absorption time
the app's calculator assumes) may be revised.
When the new photo clearly shows that such a meal was something else, the same
product again with its label readable for instance, the answer names it:

```
"revisions": [{"meal": "m1", "carbs": 48, "reason": "The pack shows 35 g a slice."}]
```

That number can move a dose, so `EarlierMeal.revision` lets little through:

- the key has to be one that was handed out, and its meal still `recent`;
- a meal the run names twice is revised once, by its first claim;
- the change has to be at least 5 g;
- a second run has to revise the same meal in the same direction
  (`MealEstimateReplies.revisions`). Of the runs that agree, the value closest
  to the logged one is kept. When two runs agree on the plate early, the third
  is stopped and those two are all there is.

The response carries what is left, with what the app needs to find the meal:

```
"revisions": [{"photo_id": "<earlier photo>", "time": 1798761600000,
               "name": "Toast", "logged_carbs": 30, "carbs": 48,
               "reason": "The pack shows 35 g a slice."}]
```

`time` is the meal's logged time, the app's key for it. The app shows the
revision in the bolus calculator and counts the carbohydrates still to arrive
into the current dose only when the user switches it on
(`insulink-app` `docs/PHOTO_REVISION.md`). Nothing here changes a logged meal.
Revisions are not stored with the photo; they are in the log of AI judgements
with the rest of the answer. An app that does not know the field ignores it.

## How it runs

The Claude Code CLI runs in its own container, `claude-runner`, which also
holds the sign-in token (`docs/CLAUDE_RUNNER.md`). `MealPhotoEstimator` asks it
over HTTP per meal, one meal at a time, with the model (`opus`, fallback
`sonnet`), the answer's schema, the system prompt and the photo message
(`MealEstimatePrompt.request`). The runner adds the fixed flags and streams the
CLI's stdout back:

```
claude -p --input-format stream-json --output-format stream-json --verbose \
  --include-partial-messages \
  --tools WebSearch --allowedTools WebSearch --disallowedTools=Bash,Edit,... \
  --strict-mcp-config --setting-sources "" --no-session-persistence \
  --model=opus --fallback-model=sonnet --json-schema=<schema> \
  --system-prompt=<prompt>
```

- The photo goes in as a base64 image block over **stdin**, never as a file.
- **Web search is the only tool**, fixed in the runner, not chosen by the api.
  A photo can carry text; a prompt injected that way has no file, shell or
  fetch tool, and the runner's container holds no `config.ini` to read anyway.
  The search runs on Anthropic's side and only sees what is already in the
  conversation (the photo and the prompt), so it reaches no server secret. The
  worst an injected search can do is waste a query or skew the numbers, which
  the user checks in the bolus calculator anyway.
- `--json-schema` makes the CLI validate the answer; `MealEstimateReply` reads
  `structured_output` from the final `result` line.

The prompt asks for one item per food, counts only the edible part (a banana
without its peel), names typical German portions as anchors (a slice of bread
45 g, a medium banana 120 g) and says to take the typical portion when unsure.
Listing the foods one by one is what keeps an oversized portion from hiding in
a single total, and lets the user see which food an odd number came from.

Before the items the model writes `visible_text`: every brand, size and
nutrition value it can read on packaging. Values then come from the packaging
first, a recognised branded product second and generic tables only last. That
order exists because of a Fassbrause: recognised correctly, but priced like a
regular lemonade from a generic table, about 10 g carbohydrates too high. Drinks
are estimated by volume (the printed bottle or can size, 1 ml as 1 g). The
schema is a text block because `JSONObject` keeps no key order, and
`visible_text` only helps when it is written before the numbers.

Each returned item also has a `source`, which the app shows beside the food:
`packaging`, `database`, `web` or `estimate`. The model names it, the server
checks it (`MealEstimateReply.backedSource`): a web value without a search and a
database value without an entry become `estimate`. Items stored before it
existed have an empty one.

Each item then carries `count` (pieces, 0 for rice, soup, drinks) and
`piece_grams` before `grams`. That exists because of four slices of toast,
stacked, estimated as two in photo after photo, with two coconut macaroons
miscounted beside them. With only `grams` to write the model never counted; now
the prompt makes it count each piece first (crust edges of a stack, halves,
pieces at the frame edge) and derive the weight from the count. Only food eaten piece by piece gets a count (slices, rolls, biscuits,
fruit); toppings such as cheese or butter, even in slices, take 0, so the app
offers no counter nobody needs. Item names are the plain food in one or two
words ("Toast", not "Toastbrot (Sandwichtoast, 4 Scheiben als 4 Dreiecke)");
the details stay in `visible_text`. The server
keeps `count` on every item and returns it; the app shows a −/+ counter for
counted foods, so a miscount is one tap instead of a new photo. Items stored
before the count existed read as 0.

The model is Opus, not Sonnet: it counts pieces on a photo noticeably better,
at the price of a slower run and more of the subscription's usage. Sonnet is
only the fallback when Opus is overloaded. The reasoning effort stays at the
CLI default: lowering it would be faster, but whether counting suffers is only
visible on real photos, so it waits for a measurement.

## Three runs, the median kept

One run alone scatters: the same plate photographed twice came back a good
deal apart. So each meal starts three runs at once and keeps the one whose
carbohydrates lie in the middle (`MealEstimateReplies.median`), as they set the
dose; the outlier on either side is dropped, and of two answers the lower one
is kept. A whole run is kept, not a median per food, since runs name and split
the foods differently. Runs that failed are left out, and only when none
answered does the estimate fail (with the usage limit if one run hit it). Two runs at most 5 g of
carbohydrates apart end the wait (`MealEstimateReplies.agree`): the median of
three always lies between any two of them, so the lower of the pair, which is
kept, is at most 5 g off it. The third run is stopped, which saves its tokens as
well. Only when the first two disagree does the answer wait for the slowest. Only the first run's steps reach the
progress, and only the kept run's database products are queued for a check.
That costs three times the tokens, but still counts as one estimate against the
daily cap.

## Product lookup

When the photo shows a branded, packaged product the model can name, and the
packaging in the photo does not already show its net weight and nutrition per
100 g, it runs ONE web search for that exact product (brand, name and size plus
"nutrition weight" in one query), preferring the manufacturer or Open Food
Facts. One query instead of several, and none when the label is readable, is
what keeps the lookup's cost to one search round. Found values beat its memory; values printed on the packaging in the
photo still beat both. Unbranded food is never looked up. That exists because
piece weights from memory drift (a bar, a pack of biscuits), and a wrong piece
weight multiplies through every counted piece.

A run takes about 5 to 20 seconds, 30 to 60 with a lookup. Every timeout on the
way is sized for that: the CLI is stopped after 120 s (by the api and by the runner), Spring's async request
timeout is 150 s, nginx reads for 150 s, and the app waits 160 s.

## Progress

`GET /v1/nutrition/estimate/progress/` answers the step the user's running
estimate is at, for the app to poll while it shows "Analysing":

```json
{ "success": true, "step": "searching", "detail": "Kinder Country 23.5 g nutrition",
  "elapsed_ms": 4100, "expected_ms": 41000 }
```

`elapsed_ms` runs from the run's first step, `expected_ms` is the median of the
last 20 successful runs (`MealEstimateDurations`), kept apart for runs with and
without a web search, since a lookup roughly triples a run. Once a run searches,
its expected duration switches to the searched median. Before any run finished
it is 15 s, or 45 s with a search. The app turns the two into a progress bar
and an "about 8 s left"; failed and cancelled runs teach nothing. The medians
live in memory and start over with the api.

`step` is `looking` (from the start), `searching` (a web search, the query as
`detail`) or `estimating` (one food, its name as `detail`). No step once the run
is over. `MealEstimateStream` reads them off the CLI's stdout line by line as the
runner streams it:
the search from the complete assistant message, the foods from the answer's
JSON pieces (`--include-partial-messages`), each once its name is fully
written. The model works the same as before, so this costs no tokens and no
time. Its thinking is not shown: English only, long, and unsettling next to a
dose. The steps live in memory (`MealEstimateProgress`), one api instance.

## Cancelling

`POST /v1/nutrition/estimate/cancel/` with `{ "run_id": "<id>" }` calls the
user's run off. The app sends it when the user takes a new photo or leaves the
camera while the estimate still runs. Dropping the request alone is not enough:
the CLI would keep running and spend the subscription's tokens on an answer
nobody reads. So `MealEstimateRuns` keeps each user's running
`MealEstimateRun`, and a cancel closes its stream from the runner; the runner
sees the hang-up and kills the CLI, which also ends the model's stream on
Anthropic's side. Tokens already used stay used.

- The cancel names its run, so a late one can never kill the next photo's run.
- A cancel that comes before its run is opened (the upload finished just as the
  user left) is kept, and the run is cancelled as it opens.
- A run still queued behind another never reaches the runner.
- The cancelled request answers `1604`, logged as no failure, and keeps no photo.

## Storage

Every successful estimate is kept in `nutrition_meal_photos`: the JPEG exactly as
the app sent it (the app's camera takes it as a 720p JPEG, a few hundred
kB) and the raw estimate, before the user corrected anything: the totals as
columns and the per-food `items` as a JSON array.

## Opening a photo again

`POST /v1/nutrition/photos/find/` with `{ "id": "<photo_id>" }` returns
`{ "image": "<base64 JPEG>" }`. Only the user who took the photo gets it; an id of
someone else's photo answers `1602` exactly like one that does not exist.

## Sign-in token

The token belongs to the runner, not the api: see `docs/CLAUDE_RUNNER.md`.

## Food database and the background check

The estimate carries the user's saved products (`MealFoodDatabase`, up to
300, one line each with the barcode) and the model takes a matching entry's
values instead of searching the web; it names the entry in the item's
`database_barcode`. Every used product that no web check has looked at yet is
queued on `ProductChecker` once the estimate has answered, so the lookup never
delays a meal. The check (`ProductCheckPrompt`, text only, web search as the one
tool) stores its answer in `nutrition_product_checks` per owner and barcode
(`Product.checkKey`). The search runs on the name and brand the owner typed, so
its answer belongs to that account alone and is never applied to another
account's products or prompt. Only a product with a retail barcode (8 to 14
digits) is looked up, and an answer whose values no real product can have
(`NutritionFacts.plausible`) counts as not found. From then on a found check's
values replace the saved ones in the prompt; a check that found nothing is kept
too, so the product is not searched again. A found check also writes its values
into the owner's saved products with that barcode (`Product.checked`, same row id); the
app adopts them with its next pull of the product list and pushes them back
with its next sync. It is applied once, so a value the user corrects afterwards
stays.

### Products learned from the web

A branded product missing from that database used to be searched again for every
photo. Now the kept run's web findings go into `nutrition_learned_products`
(`ProductLearner`), and the next estimate gets them below the scanned products,
with `web-<id>` in place of a barcode. The app's product list is untouched: it
replaces `nutrition_products` with every sync and would drop a row it does not
know.

Those values feed later doses, so not everything is kept:

- Each item names its `source`, and only `web` counts, and only when the run's
  stream shows a search. Otherwise the values are the model's memory.
- Brand and name are required, carbohydrates, fat and protein may not pass 100 g
  per 100 g, and the energy has to fit them (30 %, at least 15 kcal). That
  catches a value per piece or in kJ. It does not catch a similar product's
  label.
- Per user, because the name comes from their photo. The same brand and name
  update one row.
- A scanned product beats a learned one, so scanning it is how to correct one.
- After 180 days an entry is no longer handed out and is looked up again.
