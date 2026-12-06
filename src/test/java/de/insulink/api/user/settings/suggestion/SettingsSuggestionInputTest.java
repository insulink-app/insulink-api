package de.insulink.api.user.settings.suggestion;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Only a bounded body with settings and stats reaches the model. */
final class SettingsSuggestionInputTest {
  private static JSONObject body() {
    return new JSONObject().put("locale", "de")
      .put("settings", new JSONObject().put("insulin_duration", 4))
      .put("stats", new JSONObject().put("night", new JSONObject().put("tir", 0.8)));
  }

  @Test
  void aCompleteBodyIsRead() {
    var input = SettingsSuggestionInput.parse(body().toString()).orElseThrow();
    Assertions.assertEquals("de", input.locale());
    Assertions.assertEquals(0, input.deterministic().length());
    Assertions.assertEquals(4, input.data().getJSONObject("settings").getInt("insulin_duration"));
  }

  @Test
  void theRawReadingsReachTheModel() {
    var raw = new JSONObject().put("glucose_mgdl", new JSONArray().put(120));
    var input = SettingsSuggestionInput.parse(body().put("raw", raw).toString())
      .orElseThrow();
    Assertions.assertEquals(120,
      input.data().getJSONObject("raw").getJSONArray("glucose_mgdl").getInt(0));
  }

  @Test
  void anUnknownLocaleReadsAsEnglish() {
    var input = SettingsSuggestionInput.parse(body().put("locale", "fr").toString());
    Assertions.assertEquals("en", input.orElseThrow().locale());
  }

  @Test
  void aBodyWithoutStatsOrSettingsIsRefused() {
    var withoutStats = body();
    withoutStats.remove("stats");
    Assertions.assertTrue(SettingsSuggestionInput.parse(withoutStats.toString()).isEmpty());
    Assertions.assertTrue(SettingsSuggestionInput.parse(
      body().put("settings", "none").toString()).isEmpty());
  }

  @Test
  void aBodyThatIsNotJsonIsRefused() {
    Assertions.assertTrue(SettingsSuggestionInput.parse("not json").isEmpty());
  }

  @Test
  void aBodyOverTheLimitIsRefused() {
    var padding = "x".repeat(SettingsSuggestionInput.MAXIMUM_BYTES);
    Assertions.assertTrue(SettingsSuggestionInput.parse(
      body().put("padding", padding).toString()).isEmpty());
  }
}
