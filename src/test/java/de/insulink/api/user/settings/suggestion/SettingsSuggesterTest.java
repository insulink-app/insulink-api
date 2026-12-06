package de.insulink.api.user.settings.suggestion;

import de.insulink.api.claude.ClaudeRunnerStub;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;

/**
 * The client side against a runner on a real socket: what the model is sent,
 * and how its answer comes back validated.
 */
final class SettingsSuggesterTest {
  private static final String RESULT = new JSONObject().put("type", "result")
    .put("is_error", false).put("structured_output", new JSONObject()
      .put("summary", "Advisory only.")
      .put("suggestions", new JSONArray().put(new JSONObject()
        .put("setting", "basal").put("block", "night").put("current", 1.0)
        .put("proposed", 2.0).put("reason", "Highs at night.")))).toString();

  private ClaudeRunnerStub runner;
  private SettingsSuggester suggester;
  private final SettingsSuggestionInput input = SettingsSuggestionInput.create("de",
    new JSONObject().put("insulin_duration", 4), new JSONObject(), new JSONObject(), new JSONObject());

  @BeforeEach
  void startRunner() throws IOException {
    runner = ClaudeRunnerStub.start();
    suggester = SettingsSuggester.create(runner.client());
  }

  @AfterEach
  void stopRunner() {
    runner.close();
  }

  @Test
  void theModelGetsTheSchemaThePromptAndTheDataAsText() {
    runner.reply(RESULT + "\n");
    suggester.suggest(input).join();
    var request = new JSONObject(runner.receivedBodies().getFirst());
    Assertions.assertTrue(request.getString("json_schema").contains("correction_factor"));
    Assertions.assertTrue(request.getString("system_prompt").contains("not a medical"));
    var content = request.getJSONObject("message").getJSONObject("message")
      .getJSONArray("content");
    Assertions.assertTrue(content.getJSONObject(0).getString("text").contains("German"));
    Assertions.assertEquals(4, new JSONObject(content.getJSONObject(1).getString("text"))
      .getJSONObject("settings").getInt("insulin_duration"));
  }

  @Test
  void theAnswerComesBackValidated() {
    runner.reply(RESULT + "\n");
    var information = suggester.suggest(input).join().information();
    var suggestion = (Map<?, ?>) ((List<?>) information.get("suggestions")).getFirst();
    Assertions.assertEquals("Advisory only.", information.get("summary"));
    Assertions.assertNull(suggestion.get("proposed"));
  }

  @Test
  void aRunWithoutAnAnswerFails() {
    runner.reply("{\"type\":\"result\",\"is_error\":true,\"result\":\"Not logged in\"}\n");
    Assertions.assertThrows(CompletionException.class, () -> suggester.suggest(input).join());
  }

  @Test
  void aRefusingRunnerFails() {
    runner.status(401);
    Assertions.assertThrows(CompletionException.class, () -> suggester.suggest(input).join());
  }
}
