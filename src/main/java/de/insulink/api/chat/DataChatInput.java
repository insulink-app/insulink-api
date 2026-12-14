package de.insulink.api.chat;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * What the app sends for a chat answer: {@code locale}, the conversation so far
 * as {@code messages} ({@code role} {@code user} or {@code assistant} and
 * {@code text}, the last one the user's question) and the {@code data} summary
 * the app built. Only read, passed on to the model and forgotten.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(staticName = "create")
public final class DataChatInput {
  public static final int MAXIMUM_BYTES = 512 * 1024;
  public static final int MAXIMUM_MESSAGES = 40;
  public static final int MAXIMUM_TEXT_LENGTH = 4000;
  private static final Set<String> ROLES = Set.of("user", "assistant");

  private final String locale;
  private final JSONArray messages;
  private final JSONObject data;

  /**
   * The input, or empty for a body over {@link #MAXIMUM_BYTES}, one that is not
   * JSON, one without a {@code data} object, or a conversation that is not
   * well formed. A locale other than {@code de} reads as {@code en}.
   */
  public static Optional<DataChatInput> parse(String payload) {
    if (payload.getBytes(StandardCharsets.UTF_8).length > MAXIMUM_BYTES) {
      return Optional.empty();
    }
    try {
      return fromBody(new JSONObject(payload));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }

  private static Optional<DataChatInput> fromBody(JSONObject body) {
    var messages = body.optJSONArray("messages");
    var data = body.optJSONObject("data");
    if (data == null || messages == null || !isConversation(messages)) {
      return Optional.empty();
    }
    var locale = "de".equals(body.optString("locale")) ? "de" : "en";
    return Optional.of(create(locale, messages, data));
  }

  /** One to {@link #MAXIMUM_MESSAGES} turns, each well formed, ending in a question. */
  private static boolean isConversation(JSONArray messages) {
    var count = messages.length();
    if (count == 0 || count > MAXIMUM_MESSAGES) {
      return false;
    }
    var last = messages.optJSONObject(count - 1);
    return IntStream.range(0, count).allMatch(index -> isMessage(messages.optJSONObject(index)))
      && "user".equals(last.optString("role"));
  }

  private static boolean isMessage(JSONObject message) {
    if (message == null || !ROLES.contains(message.optString("role"))) {
      return false;
    }
    var text = message.optString("text", "");
    return !text.isBlank() && text.length() <= MAXIMUM_TEXT_LENGTH;
  }
}
