package de.insulink.api.nutrition.estimate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Of three runs on one meal the carb outliers on either side must not win, a failed
 * run must not count, and a usage limit must survive as the reason.
 */
final class MealEstimateRepliesTest {
  private static final MealEstimateReply FAILED =
    MealEstimateReply.create("java.io.IOException: claude runner answered 503");

  private static MealEstimateReply reply(double carbs) {
    return MealEstimateReply.create("{\"type\":\"result\",\"is_error\":false,"
      + "\"structured_output\":{\"name\":\"Toast\",\"items\":[{\"name\":\"Toast\","
      + "\"grams\":100,\"carbs\":" + carbs + ",\"fat\":5,\"protein\":8,\"kcal\":300}]}}");
  }

  private static double medianCarbs(MealEstimateReply... replies) {
    return MealEstimateReplies.create(List.of(replies)).median().orElseThrow()
      .estimate().orElseThrow().carbs();
  }

  @Test
  void keepsTheMiddleRun() {
    Assertions.assertEquals(50, medianCarbs(reply(80), reply(50), reply(30)));
  }

  @Test
  void keepsTheLowerMiddleOfTwoAnswered() {
    Assertions.assertEquals(40, medianCarbs(reply(60), FAILED, reply(40)));
  }

  @Test
  void twoCloseRunsAgreeAndTheLowerIsKept() {
    Assertions.assertTrue(
      MealEstimateReplies.create(List.of(reply(45), FAILED, reply(40))).agree());
    Assertions.assertEquals(40, medianCarbs(reply(45), reply(40)));
  }

  @Test
  void runsFarApartOrAloneDoNotAgree() {
    Assertions.assertFalse(
      MealEstimateReplies.create(List.of(reply(46), reply(40))).agree());
    Assertions.assertFalse(
      MealEstimateReplies.create(List.of(FAILED, FAILED, reply(40))).agree());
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
