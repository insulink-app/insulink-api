package de.insulink.api.user.settings.suggestion;

import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * The model's numbers never reach the app unchecked: a proposal further than
 * 20 % from the current value loses its number but keeps its reason, and
 * anything outside the contract is mended to a value the app knows.
 */
final class SettingsSuggestionTest {
  private static Map<String, Object> mended(JSONObject json) {
    return SettingsSuggestion.fromJson(json).orElseThrow().information();
  }

  private static JSONObject suggestion(Object current, Object proposed) {
    return new JSONObject().put("setting", "basal").put("block", "night")
      .put("current", current).put("proposed", proposed)
      .put("reason", "Lows at night.");
  }

  @Test
  void aProposalWithinTwentyPercentIsKept() {
    var information = mended(suggestion(1.0, 0.8));
    Assertions.assertEquals(0.8, information.get("proposed"));
    Assertions.assertEquals(1.0, information.get("current"));
    Assertions.assertEquals("night", information.get("block"));
  }

  @Test
  void aProposalBeyondTwentyPercentLosesItsNumberButKeepsTheReason() {
    var information = mended(suggestion(10.0, 12.5));
    Assertions.assertNull(information.get("proposed"));
    Assertions.assertEquals(10.0, information.get("current"));
    Assertions.assertEquals("Lows at night.", information.get("reason"));
  }

  @Test
  void aProposalWithoutACurrentValueIsDropped() {
    var information = mended(suggestion(JSONObject.NULL, 1.2));
    Assertions.assertNull(information.get("current"));
    Assertions.assertNull(information.get("proposed"));
  }

  @Test
  void aNonPositiveOrNonNumericValueReadsAsNull() {
    Assertions.assertNull(mended(suggestion(-1.0, 1.0)).get("current"));
    Assertions.assertNull(mended(suggestion("1.0", 1.0)).get("current"));
    Assertions.assertNull(mended(suggestion(1.0, 0.0)).get("proposed"));
  }

  @Test
  void anUnknownSettingBecomesOtherAndAnUnknownBlockNull() {
    var information = mended(suggestion(1.0, 1.0)
      .put("setting", "insulin_type").put("block", "afternoon"));
    Assertions.assertEquals("other", information.get("setting"));
    Assertions.assertNull(information.get("block"));
  }

  @Test
  void aSuggestionWithoutAReasonIsDropped() {
    Assertions.assertTrue(SettingsSuggestion.fromJson(
      suggestion(1.0, 1.0).put("reason", "  ")).isEmpty());
  }
}
