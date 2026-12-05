package de.insulink.api.user.settings.suggestion;

import de.insulink.api.claude.ClaudeRunnerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SettingsSuggestionModule {
  @Bean
  public SettingsSuggester settingsSuggester(ClaudeRunnerClient runner) {
    return SettingsSuggester.create(runner);
  }

  @Bean
  public SettingsSuggestionLimit settingsSuggestionLimit() {
    return new SettingsSuggestionLimit();
  }
}
