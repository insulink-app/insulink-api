package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerClient;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

/**
 * One estimate the user can call off while it runs. It holds the open replies
 * of the claude-runner once started, so a cancel can hang up on them and the
 * runner kills the CLIs: the model otherwise keeps spending the subscription's tokens
 * on an answer the app no longer waits for. A cancel that comes before the run
 * starts (the run still queued) keeps it from starting at all.
 */
@RequiredArgsConstructor(staticName = "create")
@Accessors(fluent = true)
public final class MealEstimateRun {
  /** The app's id for this run, empty from an app that cannot cancel. */
  @Getter
  private final String id;
  private final List<InputStream> outputs = new ArrayList<>();
  @Getter
  private volatile boolean cancelled;
  private boolean stopped;

  /**
   * Starts the CLI on the runner, or refuses when the run was called off or
   * stopped before.
   */
  public synchronized InputStream start(ClaudeRunnerClient runner, JSONObject request)
    throws IOException {
    if (stopped) {
      throw new CancellationException("meal estimate cancelled");
    }
    var output = runner.run(request);
    outputs.add(output);
    return output;
  }

  /** Calls the run off and stops its CLIs, which ends the reads of their output. */
  public synchronized void cancel() {
    cancelled = true;
    stop();
  }

  /**
   * Hangs up on the runner, which kills the CLIs; the reads of their output end
   * with whatever came so far. Used for the timeout, for a cancel and for the
   * run that is left once the others agree.
   */
  public synchronized void stop() {
    stopped = true;
    outputs.forEach(this::close);
  }

  /** Closes one reply; a reply that fails to close is already gone. */
  private void close(InputStream output) {
    try {
      output.close();
    } catch (IOException _) {
      return;
    }
  }
}
