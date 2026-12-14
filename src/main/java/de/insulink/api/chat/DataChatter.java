package de.insulink.api.chat;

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
 * Asks the model on the claude-runner to answer a question about the user's
 * data and waits for the whole answer ({@code docs/AI_DATA_CHAT.md}). Answers
 * run one after another, and a full queue answers at once instead of piling up.
 */
@RequiredArgsConstructor(staticName = "create")
public final class DataChatter {
  private static final int MAXIMUM_WAITING = 3;
  private static final int MAXIMUM_ANSWER_LENGTH = 8000;

  private final ClaudeRunnerClient runner;
  private final ExecutorService queue = new ThreadPoolExecutor(1, 1, 0,
    TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAXIMUM_WAITING));

  /** The answer, or a failed future when none came or the queue is full. */
  public CompletableFuture<String> answer(DataChatInput input) {
    var prompt = DataChatPrompt.create(input);
    try {
      return CompletableFuture.supplyAsync(() -> complete(prompt), queue)
        .thenApply(this::parse);
    } catch (RejectedExecutionException exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  private String complete(DataChatPrompt prompt) {
    try {
      return runner.complete(prompt.request());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  /** The answer cut to its maximum, or a failure that carries what the CLI said. */
  private String parse(String stdout) {
    var reply = ClaudeReply.create(stdout);
    return reply.structuredOutput()
      .map(output -> output.optString("answer", "").strip())
      .filter(answer -> !answer.isEmpty())
      .map(answer -> answer.substring(0, Math.min(MAXIMUM_ANSWER_LENGTH, answer.length())))
      .orElseThrow(() -> new CompletionException(
        new IllegalStateException("no answer, CLI said: " + reply.lastLine())));
  }
}
