package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.check.ProductChecker;
import lombok.RequiredArgsConstructor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs the headless Claude Code CLI on the photos of one meal, through the
 * claude-runner container that holds the CLI and its sign-in token (see
 * {@code docs/MEAL_PHOTO_ESTIMATE.md} and {@code docs/CLAUDE_RUNNER.md}).
 *
 * Estimates run one after another on a single thread: every run is a process of
 * its own on the runner, and the server has little memory to spare.
 * ponytail: one run at a time, a small pool if several users photograph at once.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealPhotoEstimator {
  /** Room for a product lookup on the web; matches the request timeout. */
  private static final long TIMEOUT_SECONDS = 120;

  /** Photos allowed to wait for the one running estimate; more are refused. */
  private static final int MAXIMUM_WAITING = 5;

  private final ClaudeRunnerClient runner;
  private final ProductChecker checker;
  private final ExecutorService queue = new ThreadPoolExecutor(1, 1, 0,
    TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAXIMUM_WAITING));

  /**
   * The estimate, or a failed future when the CLI gave none in time or the
   * queue is full. A full queue answers at once instead of piling up photos in
   * memory that would each wait minutes. Each step the CLI reaches goes to
   * {@code onStep} while it runs. Cancelling {@code run} stops the CLI, or keeps
   * a queued photo from starting, and fails the future.
   */
  public CompletableFuture<MealEstimate> estimate(
    MealImages images, String language, MealFoodDatabase foods,
    MealEstimateRun run,
    Consumer<MealEstimateStep> onStep
  ) {
    var prompt = MealEstimatePrompt.create(images, language, foods);
    var stream = MealEstimateStream.create(onStep);
    try {
      return CompletableFuture.supplyAsync(() -> run(prompt, stream, run), queue)
        .thenApply(stdout -> parse(stdout, foods));
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  /**
   * Queues a web check of every unchecked database product the estimate used,
   * which runs after this answer. Then the estimate, else a {@link MealEstimateLimit} when the usage limit refused
   * the run, else a failure that carries what the CLI said instead.
   */
  private MealEstimate parse(String stdout, MealFoodDatabase foods) {
    var reply = MealEstimateReply.create(stdout);
    checker.checkLater(foods.unchecked(reply.databaseBarcodes()));
    return reply.estimate()
      .orElseThrow(() -> new CompletionException(reply.limit()
        .map(IllegalStateException.class::cast)
        .orElseGet(() -> new IllegalStateException(
          "no estimate, CLI said: " + reply.lastLine()))));
  }

  /**
   * Starts the CLI on the runner, which writes the photo message to its stdin,
   * and reads its stdout to the end, line by line so {@code stream} sees each
   * event as it comes. A run past the timeout is stopped, which ends the read
   * with whatever came so far.
   */
  private String run(
    MealEstimatePrompt prompt, MealEstimateStream stream, MealEstimateRun run
  ) {
    try {
      var output = run.start(runner, prompt.request());
      CompletableFuture.delayedExecutor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .execute(run::stop);
      return readStdout(output, stream);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private String readStdout(InputStream output, MealEstimateStream stream)
    throws IOException {
    var stdout = new StringBuilder();
    try (var reader = new BufferedReader(new InputStreamReader(
      output, StandardCharsets.UTF_8))) {
      reader.lines().forEach(line -> {
        stream.accept(line);
        stdout.append(line).append('\n');
      });
    }
    return stdout.toString();
  }
}
