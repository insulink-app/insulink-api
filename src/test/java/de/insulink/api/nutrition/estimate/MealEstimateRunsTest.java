package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerStub;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * A cancel must stop exactly the run it names: the one running, the one whose
 * cancel came first, never the next photo's.
 */
final class MealEstimateRunsTest {
  private final MealEstimateRuns runs = new MealEstimateRuns();
  private final UUID userId = UUID.randomUUID();

  @Test
  void aCancelStopsTheRunItNames() {
    var run = runs.open(userId, "first");
    runs.cancel(userId, "first");
    Assertions.assertTrue(run.cancelled());
  }

  @Test
  void aCancelForAnOldRunLeavesTheNewOneAlone() {
    var run = runs.open(userId, "second");
    runs.cancel(userId, "first");
    Assertions.assertFalse(run.cancelled());
  }

  @Test
  void aCancelThatCameFirstStopsTheRunAsItOpens() {
    runs.cancel(userId, "late");
    Assertions.assertTrue(runs.open(userId, "late").cancelled());
    Assertions.assertFalse(runs.open(userId, "next").cancelled());
  }

  @Test
  void aCancelledRunNeverStartsItsProcess() throws IOException {
    try (var runner = ClaudeRunnerStub.start()) {
      var run = runs.open(userId, "queued");
      run.cancel();
      Assertions.assertThrows(CancellationException.class,
        () -> run.start(runner.client(), new JSONObject()));
      Assertions.assertTrue(runner.receivedPaths().isEmpty());
    }
  }

  @Test
  void aCancelHangsUpOnTheRunner() throws IOException, InterruptedException {
    try (var runner = ClaudeRunnerStub.start()) {
      runner.holdOpen(true);
      var run = runs.open(userId, "running");
      run.start(runner.client(), new JSONObject()).read();
      run.cancel();
      Assertions.assertTrue(runner.hungUp());
    }
  }

  /** A blocked read of the output must end once the run is stopped. */
  @Test
  void stoppingEndsTheReadOfTheOutput() throws Exception {
    try (var runner = ClaudeRunnerStub.start()) {
      runner.holdOpen(true);
      var run = runs.open(userId, "slow");
      var output = run.start(runner.client(), new JSONObject());
      var reading = CompletableFuture.runAsync(() -> drain(output));
      run.stop();
      Assertions.assertThrows(Exception.class,
        () -> reading.get(5, TimeUnit.SECONDS));
    }
  }

  private void drain(InputStream output) {
    try {
      output.transferTo(OutputStream.nullOutputStream());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  /** One estimate per user: a retake replaces the photo before it. */
  @Test
  void openingARunCallsOffTheOneTheUserStillHad() {
    var first = runs.open(userId, "first");
    var retake = runs.open(userId, "retake");
    Assertions.assertTrue(first.cancelled());
    Assertions.assertFalse(retake.cancelled());
  }

  @Test
  void aFinishedRunIsNotTouchedByTheNextOne() {
    var first = runs.open(userId, "first");
    runs.close(userId, first);
    runs.open(userId, "second");
    Assertions.assertFalse(first.cancelled());
  }

  @Test
  void anotherUsersRunIsLeftAlone() {
    var other = runs.open(UUID.randomUUID(), "other");
    runs.open(userId, "mine");
    Assertions.assertFalse(other.cancelled());
  }
}
