package de.insulink.api.user.settings.suggestion;

import de.insulink.api.ai.AiOrigin;
import de.insulink.api.claude.ClaudeReply;
import de.insulink.api.claude.ClaudeRunnerClient;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Asks the model on the claude-runner to review a user's settings and waits
 * for the whole answer (see {@code docs/SETTINGS_AI_SUGGESTIONS.md}). Reviews
 * run one after another, like the meal estimates, and a full queue answers at
 * once instead of piling up.
 */
@RequiredArgsConstructor(staticName = "create")
public final class SettingsSuggester {
  private static final int MAXIMUM_WAITING = 3;

  private final ClaudeRunnerClient runner;
  private final ExecutorService queue = new ThreadPoolExecutor(1, 1, 0,
    TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAXIMUM_WAITING));

  /** The validated review, or a failed future when none came or the queue is full. */
  public CompletableFuture<SettingsSuggestions> suggest(SettingsSuggestionInput input) {
    var prompt = SettingsSuggestionPrompt.create(input);
    try {
      return CompletableFuture.supplyAsync(() -> complete(prompt), queue)
        .thenApply(stdout -> parse(stdout, prompt.origin()));
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  private String complete(SettingsSuggestionPrompt prompt) {
    try {
      return runner.complete(prompt.request());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  /** The review, or a failure that carries what the CLI said instead. */
  private SettingsSuggestions parse(String stdout, AiOrigin asked) {
    var reply = ClaudeReply.create(stdout);
    return SettingsSuggestions.fromReply(reply)
      .map(review -> review.withOrigin(asked.answeredBy(reply.model())))
      .orElseThrow(() -> new CompletionException(
        new IllegalStateException("no suggestions, CLI said: " + reply.lastLine())));
  }
}
