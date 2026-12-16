package de.insulink.api.claude;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.mockito.Mockito;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * A claude-runner on a real local socket, answering requests side by side
 * like the real one (a meal estimate starts three). It answers {@code reply} with
 * {@code status}, or, with {@code holdOpen}, keeps streaming lines until the
 * client hangs up, which is what the real runner takes as the signal to kill
 * the CLI.
 */
@Accessors(fluent = true)
public final class ClaudeRunnerStub implements AutoCloseable {
  public static final String SECRET = "stub-secret";
  private static final byte[] KEEP_ALIVE_LINE = "{\"type\":\"ping\"}\n"
    .getBytes(StandardCharsets.UTF_8);

  private final HttpServer server;
  @Getter
  private final List<String> receivedPaths = new CopyOnWriteArrayList<>();
  @Getter
  private final List<String> receivedBodies = new CopyOnWriteArrayList<>();
  @Getter
  private final List<String> receivedAuthorizations = new CopyOnWriteArrayList<>();
  private final CountDownLatch hangUp = new CountDownLatch(1);
  @Setter
  private volatile String reply = "";
  @Setter
  private volatile int status = 200;
  @Setter
  private volatile boolean holdOpen;

  private ClaudeRunnerStub(HttpServer server) {
    this.server = server;
  }

  /** A started stub on a free port. */
  public static ClaudeRunnerStub start() throws IOException {
    var stub = new ClaudeRunnerStub(
      HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0));
    stub.server.createContext("/", stub::answer);
    stub.server.setExecutor(Executors.newCachedThreadPool());
    stub.server.start();
    return stub;
  }

  /** A client whose configuration points at this stub. */
  public ClaudeRunnerClient client() {
    var configuration = Mockito.mock(ClaudeRunnerConfiguration.class);
    Mockito.when(configuration.runnerUrl())
      .thenReturn("http://127.0.0.1:" + server.getAddress().getPort());
    Mockito.when(configuration.runnerSecret()).thenReturn(SECRET);
    return ClaudeRunnerClient.create(configuration);
  }

  /** Whether the client hung up on a held-open reply within a few seconds. */
  public boolean hungUp() throws InterruptedException {
    return hangUp.await(5, TimeUnit.SECONDS);
  }

  private void answer(HttpExchange exchange) throws IOException {
    receivedPaths.add(exchange.getRequestURI().getPath());
    receivedAuthorizations.add(String.valueOf(
      exchange.getRequestHeaders().getFirst("Authorization")));
    receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(),
      StandardCharsets.UTF_8));
    exchange.sendResponseHeaders(status, 0);
    try (var body = exchange.getResponseBody()) {
      body.write(reply.getBytes(StandardCharsets.UTF_8));
      body.flush();
      if (holdOpen) {
        streamUntilHangUp(exchange);
      }
    } catch (IOException _) {
      hangUp.countDown();
    }
  }

  /** Writes a line every few milliseconds until the write fails. */
  private void streamUntilHangUp(HttpExchange exchange) throws IOException {
    while (true) {
      exchange.getResponseBody().write(KEEP_ALIVE_LINE);
      exchange.getResponseBody().flush();
      pause();
    }
  }

  private void pause() throws IOException {
    try {
      Thread.sleep(20);
    } catch (InterruptedException exception) {
      throw new IOException(exception);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
