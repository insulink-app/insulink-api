package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.check.ProductChecker;
import de.insulink.api.nutrition.learned.ProductLearner;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Runs the headless Claude Code CLI on the photos of one meal, through the
 * claude-runner container that holds the CLI and its sign-in token (see
 * {@code docs/MEAL_PHOTO_ESTIMATE.md} and {@code docs/CLAUDE_RUNNER.md}).
 *
 * Meals are estimated one after another on a single thread: each starts
 * {@link #RUNS} processes of its own on the runner, and the server has little
 * memory to spare.
 * ponytail: one meal at a time, a small pool if several users photograph at once.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealPhotoEstimator {
  /**
   * Runs per meal, at once; {@link MealEstimateReplies} keeps the middle one,
   * or the lower of the first two that agree.
   * ponytail: 3 x the tokens and CLI processes of one run, while it still
   * counts as one estimate against the daily cap.
   */
  private static final int RUNS = 3;
  /** Room for a product lookup on the web; matches the request timeout. */
  private static final long TIMEOUT_SECONDS = 120;

  /** Photos allowed to wait for the one running estimate; more are refused. */
  private static final int MAXIMUM_WAITING = 5;

  private final ClaudeRunnerClient runner;
  private final ProductChecker checker;
  private final ProductLearner learner;
  private final ExecutorService queue = new ThreadPoolExecutor(1, 1, 0,
    TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAXIMUM_WAITING));

  /**
   * The estimate, or a failed future when no run gave one in time or the
   * queue is full. A full queue answers at once instead of piling up photos in
   * memory that would each wait minutes. Each step the first run reaches goes
   * to {@code onStep} while it runs. Cancelling {@code run} stops the CLIs, or
   * keeps a queued photo from starting, and fails the future.
   */
  public CompletableFuture<MealEstimate> estimate(
    UUID userId, MealImages images, String language, MealFoodDatabase foods,
    MealEstimateHistory history, MealEstimateRun run,
    Consumer<MealEstimateStep> onStep
  ) {
    var prompt = MealEstimatePrompt.create(images, language, foods, history);
    try {
      return CompletableFuture.supplyAsync(
        () -> median(userId, prompt, foods, history, run, onStep), queue);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  /**
   * The median of {@link #RUNS} runs ({@link MealEstimateReplies#median()}),
   * else the {@link MealEstimateLimit} or the failure of the CLI. A run called
   * off fails even when some CLIs answered before the cancel, so the app gets
   * 1604 and no photo is kept. Queues a web check of every unchecked database
   * product the kept run used, which runs after this answer, and remembers what
   * that run found on the web for the user's next estimate. The estimate
   * carries where it came from and what every run said, for the AI log, and
   * the kept run's revisions of earlier meals that a second run shares.
   */
  private MealEstimate median(
    UUID userId, MealEstimatePrompt prompt, MealFoodDatabase foods,
    MealEstimateHistory history, MealEstimateRun run,
    Consumer<MealEstimateStep> onStep
  ) {
    var replies = replies(prompt.request(), run, onStep);
    if (run.cancelled()) {
      throw new CancellationException("meal estimate cancelled");
    }
    var kept = replies.median().orElseThrow(replies::failure);
    checker.checkLater(foods.unchecked(kept.databaseBarcodes()));
    learner.learnLater(userId, kept.webItems());
    return kept.estimate().orElseThrow()
      .withOrigin(prompt.origin().answeredBy(kept.model()))
      .withRuns(replies.runsJson())
      .withRevisions(replies.revisions(kept, history));
  }

  /**
   * Runs {@link #RUNS} CLIs at once on the one {@code request}, built once
   * since it holds every photo in base64, and waits for all of them, or until
   * two agree: that stops the last one, which then counts as unanswered.
   */
  private MealEstimateReplies replies(
    JSONObject request, MealEstimateRun run,
    Consumer<MealEstimateStep> onStep
  ) {
    var arrived = new CopyOnWriteArrayList<MealEstimateReply>();
    try (var readers = Executors.newVirtualThreadPerTaskExecutor()) {
      var pending = IntStream.range(0, RUNS)
        .mapToObj(index -> CompletableFuture.supplyAsync(() -> run(request,
            MealEstimateStream.create(index == 0 ? onStep : _ -> { }), run), readers)
          .exceptionally(String::valueOf).thenApply(MealEstimateReply::create)
          .thenAccept(reply -> arrive(reply, arrived, run)))
        .toList();
      pending.forEach(CompletableFuture::join);
      return MealEstimateReplies.create(List.copyOf(arrived));
    }
  }

  private void arrive(
    MealEstimateReply reply, List<MealEstimateReply> arrived, MealEstimateRun run
  ) {
    arrived.add(reply);
    if (MealEstimateReplies.create(arrived).agree()) {
      run.stop();
    }
  }

  /**
   * Starts the CLI on the runner, which writes the photo message to its stdin,
   * and reads its stdout to the end, line by line so {@code stream} sees each
   * event as it comes. A run past the timeout is stopped, which ends the read
   * with whatever came so far.
   */
  private String run(
    JSONObject request, MealEstimateStream stream, MealEstimateRun run
  ) {
    try {
      var output = run.start(runner, request);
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
