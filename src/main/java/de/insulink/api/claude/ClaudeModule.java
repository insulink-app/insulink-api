package de.insulink.api.claude;

import org.apache.commons.configuration2.INIConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClaudeModule {
  @Bean
  public ClaudeRunnerConfiguration claudeRunnerConfiguration(INIConfiguration file) {
    var configuration = ClaudeRunnerConfiguration.create();
    configuration.load(file);
    return configuration;
  }

  @Bean
  public ClaudeRunnerClient claudeRunnerClient(ClaudeRunnerConfiguration configuration) {
    return ClaudeRunnerClient.create(configuration);
  }
}
