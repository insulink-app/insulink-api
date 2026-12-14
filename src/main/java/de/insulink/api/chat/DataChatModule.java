package de.insulink.api.chat;

import de.insulink.api.claude.ClaudeRunnerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DataChatModule {
  @Bean
  public DataChatter dataChatter(ClaudeRunnerClient runner) {
    return DataChatter.create(runner);
  }

  @Bean
  public DataChatLimit dataChatLimit() {
    return new DataChatLimit();
  }
}
