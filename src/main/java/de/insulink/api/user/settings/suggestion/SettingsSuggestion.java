package de.insulink.api.user.settings.suggestion;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One validated suggestion from the model. Anything outside the contract is
 * mended rather than passed on: an unknown {@code setting} becomes
 * {@code other}, an unknown {@code block} becomes null, a {@code current} that
 * is not a positive number becomes null, and a {@code proposed} value is only
 * kept when it lies within {@link #MAXIMUM_CHANGE} of {@code current}. A
 * dropped value leaves the reason, which still tells the user what to look at.
 */
public final class SettingsSuggestion {
  /** The largest relative change passed on, either way. */
  public static final double MAXIMUM_CHANGE = 0.2;
  private static final int MAXIMUM_REASON_LENGTH = 1000;
  private static final Set<String> SETTINGS =
    Set.of("basal", "carb_ratio", "correction_factor", "insulin_duration",
      "target", "other");
  private static final Set<String> BLOCKS =
    Set.of("night", "morning", "midday", "evening");

  private final String setting;
  private final String block;
  private final Double current;
  private final Double proposed;
  private final String reason;

  private SettingsSuggestion(
    String setting, String block, Double current, Double proposed, String reason
  ) {
    this.setting = setting;
    this.block = block;
    this.current = current;
    this.proposed = proposed;
    this.reason = reason;
  }

  /** The mended suggestion, or empty when it gives no reason. */
  public static Optional<SettingsSuggestion> fromJson(JSONObject json) {
    var reason = json.optString("reason", "").strip();
    if (reason.isEmpty()) {
      return Optional.empty();
    }
    var current = positive(json.opt("current"));
    return Optional.of(new SettingsSuggestion(
      SETTINGS.contains(json.optString("setting")) ? json.optString("setting") : "other",
      BLOCKS.contains(json.optString("block")) ? json.optString("block") : null,
      current, withinReach(current, json.opt("proposed")),
      reason.substring(0, Math.min(MAXIMUM_REASON_LENGTH, reason.length()))));
  }

  private static Double positive(Object value) {
    if (!(value instanceof Number number)) {
      return null;
    }
    var amount = number.doubleValue();
    return Double.isFinite(amount) && amount > 0 ? amount : null;
  }

  /** {@code proposed} when it is within reach of {@code current}, else null. */
  private static Double withinReach(Double current, Object proposed) {
    var amount = positive(proposed);
    if (current == null || amount == null) {
      return null;
    }
    return Math.abs(amount - current) <= current * MAXIMUM_CHANGE + 1e-9 ? amount : null;
  }

  /** The suggestion as the app gets it; absent values are JSON nulls. */
  public Map<String, Object> information() {
    var information = new HashMap<String, Object>();
    information.put("setting", setting);
    information.put("block", block);
    information.put("current", current);
    information.put("proposed", proposed);
    information.put("reason", reason);
    return information;
  }
}
