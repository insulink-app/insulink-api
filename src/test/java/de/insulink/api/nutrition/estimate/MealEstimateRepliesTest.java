package de.insulink.api.nutrition.estimate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import de.insulink.api.nutrition.Meal;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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

  private static final long NOW = 1_800_000_000_000L;
  private static final UUID PHOTO_ID = UUID.randomUUID();

  /** One meal logged from a photo twenty minutes ago with 30 g, key m1. */
  private static MealEstimateHistory history() {
    var meal = Meal.create(UUID.randomUUID(), UUID.randomUUID(),
      NOW - 20 * 60_000, 30, 120, 3,
      "[{\"name\":\"Toast\",\"photo_id\":\"" + PHOTO_ID + "\"}]", false, null);
    return MealEstimateHistory.create(List.of(meal),
      List.of(new MealPhotoSummary(PHOTO_ID, "Toast", "[]")), NOW);
  }

  /** A run that revises m1 once for each of {@code earlierCarbs}. */
  private static MealEstimateReply revising(double carbs, double... earlierCarbs) {
    var claims = Arrays.stream(earlierCarbs).mapToObj(earlier -> "{\"meal\":\"m1\","
      + "\"carbs\":" + earlier + ",\"reason\":\"The pack shows more.\"}")
      .collect(Collectors.joining(","));
    return MealEstimateReply.create("{\"type\":\"result\",\"is_error\":false,"
      + "\"structured_output\":{\"name\":\"Toast\",\"items\":[{\"name\":\"Toast\","
      + "\"grams\":100,\"carbs\":" + carbs + ",\"fat\":5,\"protein\":8,\"kcal\":300}],"
      + "\"revisions\":[" + claims + "]}}");
  }

  private static List<MealRevision> revisions(
    MealEstimateReply kept, MealEstimateReply... others
  ) {
    var replies = new java.util.ArrayList<>(List.of(others));
    replies.add(kept);
    return MealEstimateReplies.create(replies).revisions(kept, history());
  }

  /** A revision moves a dose, so one run saying so is not enough. */
  @Test
  void aRevisionOfOneRunAloneIsDropped() {
    Assertions.assertTrue(revisions(revising(50, 48), reply(50), reply(52)).isEmpty());
  }

  @Test
  void aRevisionTwoRunsShareIsKeptAtTheSmallerChange() {
    var kept = revisions(revising(50, 50), revising(52, 44), reply(51));
    Assertions.assertEquals(1, kept.size());
    Assertions.assertEquals(44, kept.getFirst().carbs());
    Assertions.assertEquals(30, kept.getFirst().loggedCarbs());
    Assertions.assertEquals(PHOTO_ID.toString(), kept.getFirst().photoId());
    Assertions.assertEquals(NOW - 20 * 60_000, kept.getFirst().time());
  }

  /** The app adds every revision to the dose, so a repeated one counts once. */
  @Test
  void aMealNamedTwiceByOneRunIsRevisedOnce() {
    var kept = revisions(revising(50, 50, 48), revising(52, 44));
    Assertions.assertEquals(1, kept.size());
    Assertions.assertEquals(44, kept.getFirst().carbs());
  }

  @Test
  void runsRevisingInOppositeDirectionsDoNotAgree() {
    Assertions.assertTrue(revisions(revising(50, 48), revising(52, 15)).isEmpty());
  }

  @Test
  void aChangeUnderFiveGramsIsNoRevision() {
    Assertions.assertTrue(revisions(revising(50, 33), revising(52, 34)).isEmpty());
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
