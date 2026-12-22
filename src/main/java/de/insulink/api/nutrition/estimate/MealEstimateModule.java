package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.check.ProductChecker;
import de.insulink.api.nutrition.learned.ProductLearner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MealEstimateModule {
  @Bean
  public MealPhotoEstimator mealPhotoEstimator(
    ClaudeRunnerClient runner, ProductChecker checker, ProductLearner learner
  ) {
    return MealPhotoEstimator.create(runner, checker, learner);
  }

  @Bean
  public MealEstimateProgress mealEstimateProgress() {
    return new MealEstimateProgress();
  }

  @Bean
  public MealEstimateAttempts mealEstimateAttempts() {
    return new MealEstimateAttempts();
  }

  @Bean
  public MealEstimateRuns mealEstimateRuns() {
    return new MealEstimateRuns();
  }
}
