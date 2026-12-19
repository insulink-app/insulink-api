package de.insulink.api.claude;

import lombok.RequiredArgsConstructor;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The CLI's stream-json stdout as the claude-runner streams it: one JSON
 * object per line, ending in a {@code "type": "result"} line that holds the
 * schema-checked {@code structured_output}. Empty when the run failed, timed
 * out, or produced no structured output (an expired token, a usage limit, an
 * empty pipe).
 */
@RequiredArgsConstructor(staticName = "create")
public final class ClaudeReply {
  private final String stdout;

  /** The answer the {@code --json-schema} asked for, from a successful result line. */
  public Optional<JSONObject> structuredOutput() {
    return events()
      .filter(line -> "result".equals(line.optString("type")))
      .filter(line -> !line.optBoolean("is_error", true))
      .map(line -> line.optJSONObject("structured_output"))
      .filter(output -> output != null)
      .findFirst();
  }

  /**
   * The model that wrote the last assistant message, which is the fallback
   * when the first one was overloaded. Empty when no message came.
   */
  public Optional<String> model() {
    return events().map(line -> line.optJSONObject("message"))
      .filter(message -> message != null)
      .map(message -> message.optString("model"))
      .filter(name -> !name.isBlank())
      .reduce((first, last) -> last);
  }

  /** Every line that is a JSON object, in order. */
  public Stream<JSONObject> events() {
    return Arrays.stream(stdout.split("\n"))
      .map(this::parseLine)
      .flatMap(Optional::stream);
  }

  /**
   * The CLI's last words, for the log when there is no answer: the result
   * line says why ("Not logged in", a usage limit). Cut to 500 characters.
   */
  public String lastLine() {
    var lines = stdout.strip().split("\n");
    var last = lines[lines.length - 1];
    return last.substring(0, Math.min(500, last.length()));
  }

  private Optional<JSONObject> parseLine(String line) {
    try {
      return Optional.of(new JSONObject(line));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }
}
