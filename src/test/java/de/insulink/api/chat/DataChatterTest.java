package de.insulink.api.chat;

import de.insulink.api.claude.ClaudeRunnerStub;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.CompletionException;

/**
 * The chat against a runner on a real socket: what the model is sent (the
 * conversation as a transcript, then the data) and how its answer comes back.
 */
final class DataChatterTest {
  private ClaudeRunnerStub runner;
  private DataChatter chatter;
  private final DataChatInput input = DataChatInput.parse(new JSONObject()
    .put("locale", "de")
    .put("messages", new JSONArray().put(new JSONObject()
      .put("role", "user").put("text", "How were my nights?")))
    .put("data", new JSONObject().put("days", new JSONArray().put(7)))
    .toString()).orElseThrow();

  @BeforeEach
  void startRunner() throws IOException {
    runner = ClaudeRunnerStub.start();
    chatter = DataChatter.create(runner.client());
  }

  @AfterEach
  void stopRunner() {
    runner.close();
  }

  private static String result(String answer) {
    return new JSONObject().put("type", "result").put("is_error", false)
      .put("structured_output", new JSONObject().put("answer", answer)).toString() + "\n";
  }

  @Test
  void theModelGetsTheSchemaTheTranscriptAndTheData() {
    runner.reply(result("Stable."));
    chatter.answer(input).join();
    var request = new JSONObject(runner.receivedBodies().getFirst());
    Assertions.assertTrue(request.getString("json_schema").contains("answer"));
    var content = request.getJSONObject("message").getJSONObject("message")
      .getJSONArray("content");
    Assertions.assertTrue(content.getJSONObject(0).getString("text").contains("German"));
    Assertions.assertTrue(content.getJSONObject(1).getString("text").contains("How were my nights?"));
    Assertions.assertEquals(7, new JSONObject(content.getJSONObject(2).getString("text"))
      .getJSONArray("days").getInt(0));
  }

  @Test
  void theAnswerComesBackStripped() {
    runner.reply(result("  Stable nights.  "));
    Assertions.assertEquals("Stable nights.", chatter.answer(input).join());
  }

  @Test
  void anEmptyAnswerFails() {
    runner.reply(result(" "));
    Assertions.assertThrows(CompletionException.class, () -> chatter.answer(input).join());
  }

  @Test
  void aRefusingRunnerFails() {
    runner.status(401);
    Assertions.assertThrows(CompletionException.class, () -> chatter.answer(input).join());
  }
}
