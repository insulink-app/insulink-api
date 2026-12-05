package de.insulink.api.claude;

import de.insulink.api.configuration.Configuration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.apache.commons.configuration2.INIConfiguration;

/**
 * Where the claude-runner container answers: {@code [claude] runner_url} in
 * {@code config.ini}. Without it, the compose service name on its default port.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(staticName = "create")
public final class ClaudeRunnerConfiguration implements Configuration {
  private static final String DEFAULT_RUNNER_URL = "http://claude-runner:8090";

  private String runnerUrl;

  @Override
  public void load(INIConfiguration file) {
    runnerUrl = file.getString("claude.runner_url", DEFAULT_RUNNER_URL);
  }
}
