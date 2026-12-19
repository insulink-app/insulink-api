package de.insulink.api.nutrition.estimate;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * How fast Claude reckons the whole meal reaches the blood, and how it would
 * split the meal's bolus for that: {@code nowPercent} of the insulin at once,
 * the rest spread over {@code overMinutes}. A suggestion for the app's split
 * controls, which the user sees and can change before any dose; never a dose
 * input on its own.
 *
 * Only a slow meal is split. A fast or medium one reads as 100 % now over 0
 * minutes whatever the model wrote next to it: insulin held back for a meal
 * that arrives quickly comes after the peak.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MealAbsorption {
  private static final String SLOW = "slow";
  private static final Set<String> SPEEDS = Set.of("fast", "medium", SLOW);
  /** The shares and durations the app's split controls offer. */
  private static final Set<Integer> NOW_PERCENTS = Set.of(25, 50, 75);
  private static final Set<Integer> OVER_MINUTES = Set.of(30, 60, 90, 120);
  private static final int WHOLE = 100;
  /** One sentence is shown under the meal; anything longer is cut. */
  private static final int MAX_REASON = 200;

  private final String speed;
  private final int nowPercent;
  private final int overMinutes;
  private final String reason;

  /**
   * Reads the {@code absorption} object of the structured output, or the text
   * {@link #json()} stored. Empty for an unknown speed or a malformed object,
   * so the app falls back to its own rule instead of trusting half an answer.
   */
  public static Optional<MealAbsorption> fromJson(JSONObject json) {
    try {
      var speed = json.getString("speed");
      if (!SPEEDS.contains(speed)) {
        return Optional.empty();
      }
      var nowPercent = json.getInt("now_percent");
      var overMinutes = json.getInt("over_minutes");
      var split = SLOW.equals(speed) && NOW_PERCENTS.contains(nowPercent)
        && OVER_MINUTES.contains(overMinutes);
      return Optional.of(new MealAbsorption(speed, split ? nowPercent : WHOLE,
        split ? overMinutes : 0, shortened(json.optString("reason"))));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }

  private static String shortened(String reason) {
    var trimmed = reason.strip();
    return trimmed.length() > MAX_REASON ? trimmed.substring(0, MAX_REASON) : trimmed;
  }

  /** The snake_case fields, for the response and the stored record. */
  public Map<String, Object> information() {
    return Map.of("speed", speed, "now_percent", nowPercent,
      "over_minutes", overMinutes, "reason", reason);
  }

  /** The form it is stored in, read back by {@link #fromJson}. */
  public String json() {
    return new JSONObject(information()).toString();
  }
}
