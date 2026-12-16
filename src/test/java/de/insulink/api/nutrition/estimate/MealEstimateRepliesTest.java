package de.insulink.api.nutrition.estimate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Of three runs on one meal the outliers on either side must not win, a failed
 * run must not count, and a usage limit must survive as the reason.
 */
final class MealEstimateRepliesTest {
  private static final MealEstimateReply FAILED =
    MealEstimateReply.create("java.io.IOException: claude runner answered 503");

  private static MealEstimateReply reply(double kcal) {
    return MealEstimateReply.create("{\"type\":\"result\",\"is_error\":false,"
      + "\"structured_output\":{\"name\":\"Toast\",\"items\":[{\"name\":\"Toast\","
      + "\"grams\":100,\"carbs\":40,\"fat\":5,\"protein\":8,\"kcal\":" + kcal + "}]}}");
  }

  private static double medianKcal(MealEstimateReply... replies) {
    return MealEstimateReplies.create(List.of(replies)).median().orElseThrow()
      .estimate().orElseThrow().kcal();
  }

  @Test
  void keepsTheMiddleRun() {
    Assertions.assertEquals(300, medianKcal(reply(450), reply(300), reply(200)));
  }

  @Test
  void keepsTheLowerMiddleOfTwoAnswered() {
    Assertions.assertEquals(250, medianKcal(reply(300), FAILED, reply(250)));
  }

  @Test
  void noAnswerFailsWithTheUsageLimit() {
    var limited = MealEstimateReply.create("{\"type\":\"rate_limit_event\","
      + "\"rate_limit_info\":{\"status\":\"rejected\",\"resetsAt\":1700000000}}");
    var replies = MealEstimateReplies.create(List.of(FAILED, limited));
    Assertions.assertTrue(replies.median().isEmpty());
    Assertions.assertInstanceOf(MealEstimateLimit.class, replies.failure());
  }
}
