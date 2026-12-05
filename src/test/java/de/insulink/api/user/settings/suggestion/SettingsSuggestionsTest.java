package de.insulink.api.user.settings.suggestion;

import de.insulink.api.claude.ClaudeReply;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/** The review comes from the CLI's result line, validated item by item. */
final class SettingsSuggestionsTest {
  private static JSONObject item(String reason) {
    return new JSONObject().put("setting", "carb_ratio").put("block", "morning")
      .put("current", 10).put("proposed", 9).put("reason", reason);
  }

  private static String resultLine(JSONObject output) {
    return new JSONObject().put("type", "result").put("is_error", false)
      .put("structured_output", output).toString();
  }

  @Test
  void theReviewIsReadFromTheResultLine() {
    var output = new JSONObject().put("summary", "Mostly fine.")
      .put("suggestions", new JSONArray().put(item("Highs after breakfast.")));
    var information = SettingsSuggestions.fromReply(ClaudeReply.create(
      "{\"type\":\"system\"}\n" + resultLine(output) + "\n")).orElseThrow().information();
    Assertions.assertEquals("Mostly fine.", information.get("summary"));
    Assertions.assertEquals(1, ((List<?>) information.get("suggestions")).size());
  }

  @Test
  void aRunWithoutResultGivesNoReview() {
    Assertions.assertTrue(SettingsSuggestions.fromReply(
      ClaudeReply.create("{\"type\":\"result\",\"is_error\":true}\n")).isEmpty());
  }

  @Test
  void itemsWithoutReasonAndNonObjectsAreLeftOutAndTheListIsCapped() {
    var items = new JSONArray().put("text").put(item(""));
    for (var index = 0; index < 20; index++) {
      items.put(item("Reason " + index));
    }
    var information = SettingsSuggestions.fromJson(
      new JSONObject().put("summary", "").put("suggestions", items)).information();
    Assertions.assertEquals(12, ((List<?>) information.get("suggestions")).size());
  }
}
