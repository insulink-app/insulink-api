package de.insulink.api.claude;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The wire contract with the claude-runner container, checked against a real
 * socket: the request goes to {@code /run} as it was built, the CLI's output
 * comes back as a stream, a refusal fails the call, and closing the stream
 * hangs up so the runner can kill the CLI.
 */
final class ClaudeRunnerClientTest {
  private ClaudeRunnerStub runner;
  private ClaudeRunnerClient client;

  @BeforeEach
  void startRunner() throws IOException {
    runner = ClaudeRunnerStub.start();
    client = runner.client();
  }

  @AfterEach
  void stopRunner() {
    runner.close();
  }

  @Test
  void theRequestGoesToTheRunEndpointAsBuilt() throws IOException {
    client.run(new JSONObject().put("model", "opus")).close();
    Assertions.assertEquals("/run", runner.receivedPaths().getFirst());
    Assertions.assertEquals("opus",
      new JSONObject(runner.receivedBodies().getFirst()).getString("model"));
  }

  @Test
  void theSharedSecretTravelsAsABearerToken() throws IOException {
    client.run(new JSONObject()).close();
    Assertions.assertEquals("Bearer " + ClaudeRunnerStub.SECRET,
      runner.receivedAuthorizations().getFirst());
  }

  @Test
  void theCliOutputComesBackAsSent() throws IOException {
    runner.reply("{\"type\":\"system\"}\n{\"type\":\"result\"}\n");
    try (var output = client.run(new JSONObject())) {
      Assertions.assertEquals("{\"type\":\"system\"}\n{\"type\":\"result\"}\n",
        new String(output.readAllBytes(), StandardCharsets.UTF_8));
    }
  }

  @Test
  void aRefusedRequestFailsWithTheRunnersAnswer() {
    runner.status(400);
    runner.reply("bad request");
    var failure = Assertions.assertThrows(IOException.class,
      () -> client.run(new JSONObject()));
    Assertions.assertTrue(failure.getMessage().contains("400"));
  }

  @Test
  void closingTheOutputHangsUpOnTheRunner() throws IOException, InterruptedException {
    runner.holdOpen(true);
    var output = client.run(new JSONObject());
    output.read();
    output.close();
    Assertions.assertTrue(runner.hungUp());
  }
}
