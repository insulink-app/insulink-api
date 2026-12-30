package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerStub;
import de.insulink.api.nutrition.check.ProductChecker;
import de.insulink.api.nutrition.learned.ProductLearner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * A meal starts three runs on the runner and answers with one of them, without
 * the third when two agree; a
 * cancel stops every run and fails the estimate even when runs answered.
 */
final class MealPhotoEstimatorTest {
  private static final String RESULT = "{\"type\":\"result\",\"is_error\":false,"
    + "\"structured_output\":{\"name\":\"Toast\",\"items\":[{\"name\":\"Toast\","
    + "\"grams\":50,\"carbs\":24,\"fat\":2,\"protein\":4,\"kcal\":130}]}}\n";

  private static final UUID USER_ID = UUID.randomUUID();
  private final ProductLearner learner = Mockito.mock(ProductLearner.class);

  private static final MealImages IMAGES = MealImages.create(List.of(
    MealImage.fromBase64(Base64.getEncoder().encodeToString(new byte[]{1, 2}))));

  @Test
  void answersOnceTwoRunsAgree() throws Exception {
    try (var stub = ClaudeRunnerStub.start()) {
      stub.reply(RESULT);
      var estimate = estimator(stub).estimate(USER_ID, IMAGES, "de",
        MealFoodDatabase.empty(), MealEstimateHistory.empty(),
        MealEstimateRun.create("run"), _ -> { })
        .get(10, TimeUnit.SECONDS);
      Assertions.assertEquals(24, estimate.carbs());
      Assertions.assertTrue(stub.receivedBodies().size() >= 2);
      Mockito.verify(learner).learnLater(USER_ID, List.of());
    }
  }

  @Test
  void aCancelStopsTheRunsAndFailsTheEstimate() throws Exception {
    try (var stub = ClaudeRunnerStub.start()) {
      stub.reply(RESULT).holdOpen(true);
      var run = MealEstimateRun.create("run");
      var pending = estimator(stub).estimate(USER_ID, IMAGES, "de",
        MealFoodDatabase.empty(), MealEstimateHistory.empty(), run, _ -> { });
      waitForRuns(stub);
      run.cancel();
      Assertions.assertTrue(stub.hungUp());
      Assertions.assertThrows(ExecutionException.class,
        () -> pending.get(10, TimeUnit.SECONDS));
    }
  }

  private MealPhotoEstimator estimator(ClaudeRunnerStub stub) {
    return MealPhotoEstimator.create(stub.client(),
      Mockito.mock(ProductChecker.class), learner);
  }

  private void waitForRuns(ClaudeRunnerStub stub) throws InterruptedException {
    while (stub.receivedBodies().size() < 3) {
      Thread.sleep(10);
    }
  }
}
