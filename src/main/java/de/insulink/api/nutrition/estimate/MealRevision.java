package de.insulink.api.nutrition.estimate;

import java.util.Map;

/**
 * The model's second look at an earlier meal: a new photo showed that the meal
 * logged at {@code time} (epoch ms, the app's key for it) had {@code carbs}
 * grams of carbohydrates and not the {@code loggedCarbs} it was dosed for.
 * A suggestion for the bolus calculator, where the user decides whether the
 * difference still to arrive goes into the current dose.
 */
public record MealRevision(
  String photoId, long time, String name, double loggedCarbs, double carbs,
  String reason
) {
  /** The snake_case fields, for the response and the log of AI judgements. */
  public Map<String, Object> information() {
    return Map.of("photo_id", photoId, "time", time, "name", name,
      "logged_carbs", loggedCarbs, "carbs", carbs, "reason", reason);
  }
}
