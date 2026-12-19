package de.insulink.api.user.settings.suggestion;

import de.insulink.api.ai.AiOrigin;
import de.insulink.api.claude.ClaudeReply;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * The model's review of the user's settings, validated: a {@code summary} and
 * at most {@link #MAXIMUM_SUGGESTIONS} mended {@link SettingsSuggestion}s.
 * Advisory only: nothing here is stored or applied.
 */
public final class SettingsSuggestions {
  private static final int MAXIMUM_SUGGESTIONS = 12;
  private static final int MAXIMUM_SUMMARY_LENGTH = 2000;

  private final String summary;
  private final List<SettingsSuggestion> suggestions;
  /** Which model and prompt gave the review; null until the suggester says. */
  private final AiOrigin origin;

  private SettingsSuggestions(String summary, List<SettingsSuggestion> suggestions,
    AiOrigin origin) {
    this.summary = summary;
    this.suggestions = suggestions;
    this.origin = origin;
  }

  public SettingsSuggestions withOrigin(AiOrigin origin) {
    return new SettingsSuggestions(summary, suggestions, origin);
  }

  public AiOrigin origin() {
    return origin;
  }

  /** The review in the CLI's output, or empty when the run gave none. */
  public static Optional<SettingsSuggestions> fromReply(ClaudeReply reply) {
    return reply.structuredOutput().map(SettingsSuggestions::fromJson);
  }

  /** Validates the structured output; a missing list reads as no suggestions. */
  public static SettingsSuggestions fromJson(JSONObject output) {
    var summary = output.optString("summary", "").strip();
    var items = output.optJSONArray("suggestions", new JSONArray());
    return new SettingsSuggestions(
      summary.substring(0, Math.min(MAXIMUM_SUMMARY_LENGTH, summary.length())),
      IntStream.range(0, items.length())
        .mapToObj(items::optJSONObject)
        .filter(item -> item != null)
        .map(SettingsSuggestion::fromJson)
        .flatMap(Optional::stream)
        .limit(MAXIMUM_SUGGESTIONS)
        .toList(), null);
  }

  /** {@code summary} and {@code suggestions}, as the endpoint answers them. */
  public Map<String, Object> information() {
    return Map.of("summary", summary, "suggestions",
      suggestions.stream().map(SettingsSuggestion::information).toList());
  }
}
