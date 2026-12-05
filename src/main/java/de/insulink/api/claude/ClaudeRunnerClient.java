package de.insulink.api.claude;

import lombok.RequiredArgsConstructor;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Calls the internal claude-runner container, which runs the headless Claude
 * Code CLI and holds its sign-in token (see {@code docs/CLAUDE_RUNNER.md}). The
 * reply is the CLI's stream-json stdout, readable line by line while the run
 * goes on. Closing it hangs up, and the runner kills the CLI.
 *
 * HTTP/1.1 on purpose: closing an unfinished reply then closes the connection,
 * which is how the runner learns the run was called off.
 */
@RequiredArgsConstructor(staticName = "create")
public final class ClaudeRunnerClient {
  private static final HttpClient HTTP = HttpClient.newBuilder()
    .version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(5))
    .build();

  private final ClaudeRunnerConfiguration configuration;

  /**
   * Starts a run and returns the CLI's output as it streams in, or fails when
   * the runner cannot be reached or refuses the request.
   */
  public InputStream run(JSONObject request) throws IOException {
    var response = send(request);
    if (response.statusCode() != 200) {
      throw refused(response);
    }
    return response.body();
  }

  private HttpResponse<InputStream> send(JSONObject request) throws IOException {
    var httpRequest = HttpRequest.newBuilder()
      .uri(URI.create(configuration.runnerUrl() + "/run"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
      .build();
    try {
      return HTTP.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new InterruptedIOException("claude runner call interrupted");
    }
  }

  private IOException refused(HttpResponse<InputStream> response) throws IOException {
    try (var body = response.body()) {
      return new IOException("claude runner answered " + response.statusCode()
        + ": " + new String(body.readAllBytes(), StandardCharsets.UTF_8));
    }
  }
}
