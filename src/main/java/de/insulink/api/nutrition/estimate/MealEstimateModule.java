package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MealEstimateModule {
  @Bean
  public MealPhotoEstimator mealPhotoEstimator(ClaudeRunnerClient runner) {
    return MealPhotoEstimator.create(runner);
  }

  @Bean
  public MealEstimateProgress mealEstimateProgress() {
    return new MealEstimateProgress();
  }

  @Bean
  public MealEstimateRuns mealEstimateRuns() {
    return new MealEstimateRuns();
  }
}
