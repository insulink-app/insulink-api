# The log of AI judgements

An AI judgement can reach a dose. The photo estimate sets a meal's
carbohydrates and can switch a split bolus on; the settings review proposes
therapy values. So every judgement is written down before it is answered, and
the app reports afterwards what became of it. Table `ai_decisions`, one row per
judgement (`AiDecision`).

| Column | Holds |
|---|---|
| `id` | the row's id; for a photo estimate it is the `photo_id` |
| `user_id`, `at` | whose, and when (epoch ms) |
| `kind` | `meal_estimate` or `settings_review` |
| `model` | the model that answered, the fallback included; the alias asked for when the run names none |
| `prompt_version` | a 12 character hash of the fixed prompt texts (system prompt and schema), which moves by itself when they change |
| `advice` | everything the model said, as JSON |
| `outcome`, `decided_at` | the latest report's outcome and time, null until the app reports |
| `applied` | every report as a JSON array of `at`, `outcome` and `values`; it only grows |

## What `advice` holds

- **`meal_estimate`**: the answer the app got (totals, items, `absorption`) and
  `runs`, what each of the three runs said: `carbs`, `fat` and `absorption`, or
  `answered: false`. A run stopped because two others already agreed counts as
  unanswered. The kept run is the one whose values the answer repeats.
- **`settings_review`**: `summary` and `suggestions` as answered.

## Written before the answer

Both endpoints save the row and only then answer. When the row cannot be
written the request fails (1601 for the estimate, 1701 for the review): advice
that could not be documented does not reach the app.

## The outcome

`POST /ai/decisions/outcome/` with `id`, `outcome` and optionally `applied`,
the values actually used. Each call adds a report, none replaces an earlier
one: a settings review is adopted row by row.

| `outcome` | Means |
|---|---|
| `automatic` | applied without the user choosing it (the split switched itself on) |
| `accepted` | taken as proposed |
| `changed` | taken with other values |
| `discarded` | not taken |

1900 for a row that does not exist or is someone else's, 1901 for an unknown
outcome or once the reports of one row pass 16000 characters. A row with no outcome was never reported on, which an app older
than this log leaves for every judgement.

## Reading it

`GET /ai/decisions/find/` answers `decisions`, every row oldest first, with
`advice` as a nested object and `applied` as the list of reports. The panel's account export reads it.

The data chat is not logged: it answers questions and proposes nothing the app
can apply.
