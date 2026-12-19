package de.insulink.api.nutrition.estimate;

import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The absorption sets how a bolus is timed, so only an answer that hangs
 * together may reach the app: a split for a slow meal, with a share and a
 * duration its controls offer. Anything else reads as no split or as nothing.
 */
final class MealAbsorptionTest {
  private static JSONObject answer(String speed, int nowPercent, int overMinutes) {
    return new JSONObject().put("speed", speed).put("now_percent", nowPercent)
      .put("over_minutes", overMinutes).put("reason", " Pizza with cheese. ");
  }

  @Test
  void aSlowMealKeepsItsSplit() {
    var absorption = MealAbsorption.fromJson(answer("slow", 50, 90)).orElseThrow();
    Assertions.assertEquals("slow", absorption.speed());
    Assertions.assertEquals(50, absorption.nowPercent());
    Assertions.assertEquals(90, absorption.overMinutes());
    Assertions.assertEquals("Pizza with cheese.", absorption.reason());
  }

  @Test
  void aFastOrMediumMealIsNeverSplit() {
    for (var speed : new String[]{"fast", "medium"}) {
      var absorption = MealAbsorption.fromJson(answer(speed, 50, 90)).orElseThrow();
      Assertions.assertEquals(100, absorption.nowPercent());
      Assertions.assertEquals(0, absorption.overMinutes());
    }
  }

  @Test
  void aSlowMealWithAShareOrTimeTheAppCannotSetIsNotSplit() {
    var oddShare = MealAbsorption.fromJson(answer("slow", 10, 90)).orElseThrow();
    var oddTime = MealAbsorption.fromJson(answer("slow", 50, 240)).orElseThrow();
    Assertions.assertEquals(100, oddShare.nowPercent());
    Assertions.assertEquals(0, oddShare.overMinutes());
    Assertions.assertEquals(100, oddTime.nowPercent());
  }

  @Test
  void anUnknownSpeedOrAMissingFieldIsNoAnswer() {
    Assertions.assertTrue(MealAbsorption.fromJson(answer("instant", 100, 0)).isEmpty());
    Assertions.assertTrue(MealAbsorption.fromJson(
      new JSONObject().put("speed", "slow")).isEmpty());
  }

  @Test
  void aLongReasonIsCut() {
    var lengthy = answer("slow", 50, 90).put("reason", "x".repeat(500));
    Assertions.assertEquals(200,
      MealAbsorption.fromJson(lengthy).orElseThrow().reason().length());
  }

  @Test
  void theStoredFormReadsBackTheSame() {
    var absorption = MealAbsorption.fromJson(answer("slow", 75, 60)).orElseThrow();
    var read = MealAbsorption.fromJson(new JSONObject(absorption.json())).orElseThrow();
    Assertions.assertEquals(absorption.information(), read.information());
  }
}
