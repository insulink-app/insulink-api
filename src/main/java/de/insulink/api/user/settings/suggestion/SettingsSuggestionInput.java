package de.insulink.api.user.settings.suggestion;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * What the app sends for a settings review: {@code locale}, its current
 * {@code settings}, the per time block {@code stats} it computed and its own
 * {@code deterministic} suggestions and the {@code raw} readings and meals. Only read, passed on to the model and
 * forgotten; nothing of it is stored.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(staticName = "create")
public final class SettingsSuggestionInput {
  public static final int MAXIMUM_BYTES = 256 * 1024;

  private final String locale;
  private final JSONObject settings;
  private final JSONObject stats;
  private final JSONObject deterministic;
  private final JSONObject raw;

  /**
   * The input, or empty for a body over {@link #MAXIMUM_BYTES}, one that is not
   * JSON, or one without {@code settings} and {@code stats} objects. A locale
   * other than {@code de} reads as {@code en}; {@code deterministic} and {@code raw} are optional.
   */
  public static Optional<SettingsSuggestionInput> parse(String payload) {
    if (payload.getBytes(StandardCharsets.UTF_8).length > MAXIMUM_BYTES) {
      return Optional.empty();
    }
    try {
      return fromBody(new JSONObject(payload));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }

  private static Optional<SettingsSuggestionInput> fromBody(JSONObject body) {
    var settings = body.optJSONObject("settings");
    var stats = body.optJSONObject("stats");
    if (settings == null || stats == null) {
      return Optional.empty();
    }
    var locale = "de".equals(body.optString("locale")) ? "de" : "en";
    var deterministic = body.optJSONObject("deterministic", new JSONObject());
    var raw = body.optJSONObject("raw", new JSONObject());
    return Optional.of(create(locale, settings, stats, deterministic, raw));
  }

  /** The data part of the model's message, as one JSON document. */
  public JSONObject data() {
    return new JSONObject()
      .put("settings", settings)
      .put("stats", stats)
      .put("deterministic", deterministic)
      .put("raw", raw);
  }
}
