package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Meal;
import lombok.RequiredArgsConstructor;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * One photographed meal the user logged, under the short {@code key} the model
 * names it by: what the estimate said then ({@code photo}) and what went into
 * the log after the user's corrections ({@code meal}).
 */
@RequiredArgsConstructor(staticName = "create")
final class EarlierMeal {
  /**
   * How long after a meal a new photo may still revise it. Past that its
   * carbohydrates have arrived, and a correction no longer belongs in a dose.
   * The app's absorption time ({@code CarbsOnBoard.absorption}): it counts
   * only what is still to arrive, so a later revision would be answered and
   * then dropped there.
   */
  private static final Duration RECENT = Duration.ofHours(2);
  /** Below this many grams a revision is noise: half a unit at 10 g per unit. */
  private static final double MINIMUM_CHANGE = 5;
  private static final int MAX_REASON = 200;

  private final String key;
  private final Meal meal;
  private final MealPhotoSummary photo;
  private final long now;

  String key() {
    return key;
  }

  boolean recent() {
    return now - meal.time() <= RECENT.toMillis();
  }

  /**
   * key | age | meal name | what was estimated | what was logged. One line
   * whatever a name holds, so a line break in one cannot start a line of its
   * own.
   */
  String line() {
    return String.join(" | ", key, age() + (recent() ? ", recent" : ""),
      photo.name(),
      "estimated: " + foods(photo.items(), this::estimatedFood),
      "logged " + whole(meal.carbs()) + " g carbs: "
        + foods(meal.entries(), this::loggedFood)).replaceAll("\\R", " ");
  }

  /**
   * The revision of this meal to {@code carbs}, when it holds up: the meal is
   * {@link #recent()}, the change is at least {@link #MINIMUM_CHANGE}, and one
   * of the {@code secondOpinions} (what the other runs revised this meal to)
   * changes it in the same direction. One run alone scatters, and this number
   * moves a dose. Of those that agree the value closest to the logged one is
   * kept, the smaller correction being the safer error.
   */
  Optional<MealRevision> revision(
    double carbs, String reason, List<Double> secondOpinions
  ) {
    var agreeing = secondOpinions.stream()
      .filter(other -> changes(other) && sameDirection(carbs, other)).toList();
    if (!recent() || !changes(carbs) || agreeing.isEmpty()) {
      return Optional.empty();
    }
    return Stream.concat(Stream.of(carbs), agreeing.stream())
      .min(Comparator.comparingDouble(value -> Math.abs(value - meal.carbs())))
      .map(kept -> new MealRevision(photo.id().toString(), meal.time(),
        photo.name(), meal.carbs(), kept, shortened(reason)));
  }

  private boolean changes(double carbs) {
    return Double.isFinite(carbs) && carbs >= 0
      && Math.abs(carbs - meal.carbs()) >= MINIMUM_CHANGE;
  }

  private boolean sameDirection(double carbs, double other) {
    return Math.signum(carbs - meal.carbs()) == Math.signum(other - meal.carbs());
  }

  private String shortened(String reason) {
    var trimmed = reason.strip();
    return trimmed.length() > MAX_REASON ? trimmed.substring(0, MAX_REASON) : trimmed;
  }

  private String age() {
    var minutes = Math.max(0, (now - meal.time()) / 60_000);
    if (minutes < 180) {
      return minutes + " min ago";
    }
    return minutes < 2880 ? minutes / 60 + " h ago" : minutes / 1440 + " d ago";
  }

  /** The foods of a JSON array as one text, "-" for none or an unreadable one. */
  private String foods(String json, Function<JSONObject, String> food) {
    try {
      var array = new JSONArray(json == null || json.isBlank() ? "[]" : json);
      var foods = IntStream.range(0, array.length()).mapToObj(array::optJSONObject)
        .filter(Objects::nonNull).map(food).collect(Collectors.joining("; "));
      return foods.isEmpty() ? "-" : foods;
    } catch (JSONException _) {
      return "-";
    }
  }

  private String estimatedFood(JSONObject item) {
    var count = item.optInt("count");
    return item.optString("name") + (count > 0 ? " " + count + " pcs" : "")
      + " " + whole(item.optDouble("grams", 0)) + " g, "
      + whole(item.optDouble("carbs", 0)) + " g carbs";
  }

  private String loggedFood(JSONObject entry) {
    return entry.optString("name") + " " + whole(entry.optDouble("amount", 0))
      + " " + entry.optString("unit", "g") + ", "
      + whole(entry.optDouble("carbs", 0)) + " g carbs";
  }

  private String whole(double value) {
    return String.format(Locale.ROOT, "%.0f", value);
  }
}
