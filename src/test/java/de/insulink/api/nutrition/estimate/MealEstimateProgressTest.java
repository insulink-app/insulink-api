package de.insulink.api.nutrition.estimate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The app polls the step while it waits: it must see the latest one of its own
 * run only, nothing once the run is over, and a duration to expect that
 * follows the runs that finished.
 */
final class MealEstimateProgressTest {
  private final AtomicLong now = new AtomicLong(1_000);
  private final MealEstimateProgress progress = new MealEstimateProgress(now::get);
  private final UUID userId = UUID.randomUUID();

  @Test
  void theLatestStepOfTheUsersRunIsCurrent() {
    progress.report(userId, MealEstimateStep.looking());
    progress.report(userId, MealEstimateStep.create("estimating", "Toast"));
    var step = progress.current(userId).orElseThrow();
    Assertions.assertEquals("estimating", step.step());
    Assertions.assertEquals("Toast", progress.information(userId).get("detail"));
    Assertions.assertTrue(progress.current(UUID.randomUUID()).isEmpty());
  }

  @Test
  void aFinishedRunHasNoStep() {
    progress.report(userId, MealEstimateStep.looking());
    progress.finish(userId, true);
    Assertions.assertTrue(progress.current(userId).isEmpty());
    Assertions.assertTrue(progress.information(userId).isEmpty());
  }

  @Test
  void theElapsedTimeRunsFromTheFirstStep() {
    progress.report(userId, MealEstimateStep.looking());
    now.addAndGet(4_000);
    progress.report(userId, MealEstimateStep.create("estimating", "Toast"));
    Assertions.assertEquals(4_000L, progress.information(userId).get("elapsed_ms"));
  }

  @Test
  void finishedRunsTeachTheExpectedDuration() {
    progress.report(userId, MealEstimateStep.looking());
    now.addAndGet(9_000);
    progress.finish(userId, true);
    progress.report(userId, MealEstimateStep.looking());
    Assertions.assertEquals(9_000L, progress.information(userId).get("expected_ms"));
  }

  @Test
  void aSearchExpectsTheLongerRuns() {
    progress.report(userId, MealEstimateStep.looking());
    var plain = (long) progress.information(userId).get("expected_ms");
    progress.report(userId, MealEstimateStep.create("searching", "Kinder Country"));
    Assertions.assertTrue((long) progress.information(userId).get("expected_ms") > plain);
  }

  @Test
  void aFailedRunTeachesNothing() {
    progress.report(userId, MealEstimateStep.looking());
    now.addAndGet(120_000);
    progress.finish(userId, false);
    progress.report(userId, MealEstimateStep.looking());
    Assertions.assertEquals(15_000L, progress.information(userId).get("expected_ms"));
  }
}
