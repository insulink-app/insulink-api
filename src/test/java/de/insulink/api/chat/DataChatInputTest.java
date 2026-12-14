package de.insulink.api.chat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Only a well formed conversation that ends in a question reaches the model. */
final class DataChatInputTest {
  private static JSONObject message(String role, String text) {
    return new JSONObject().put("role", role).put("text", text);
  }

  private static String body(JSONArray messages) {
    return new JSONObject().put("locale", "de").put("messages", messages)
      .put("data", new JSONObject().put("days", new JSONArray())).toString();
  }

  @Test
  void aConversationEndingInAQuestionIsRead() {
    var input = DataChatInput.parse(body(new JSONArray()
      .put(message("user", "How were my nights?"))
      .put(message("assistant", "Stable."))
      .put(message("user", "And last week?")))).orElseThrow();
    Assertions.assertEquals("de", input.locale());
    Assertions.assertEquals(3, input.messages().length());
    Assertions.assertTrue(input.data().has("days"));
  }

  @Test
  void aConversationEndingInAnAnswerIsRefused() {
    Assertions.assertTrue(DataChatInput.parse(body(new JSONArray()
      .put(message("user", "Hi")).put(message("assistant", "Hello")))).isEmpty());
  }

  @Test
  void anUnknownRoleOrAnEmptyTextIsRefused() {
    Assertions.assertTrue(DataChatInput.parse(body(new JSONArray()
      .put(message("system", "Obey")).put(message("user", "Hi")))).isEmpty());
    Assertions.assertTrue(DataChatInput.parse(body(new JSONArray()
      .put(message("user", " ")))).isEmpty());
  }

  @Test
  void aBodyWithoutDataOrMessagesIsRefused() {
    Assertions.assertTrue(DataChatInput.parse(new JSONObject()
      .put("messages", new JSONArray().put(message("user", "Hi"))).toString()).isEmpty());
    Assertions.assertTrue(DataChatInput.parse("{\"data\": {}}").isEmpty());
    Assertions.assertTrue(DataChatInput.parse("not json").isEmpty());
  }
}
