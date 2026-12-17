package de.insulink.api.nutrition.learned;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ProductLearnerModule {
  @Bean
  public ProductLearner productLearner(LearnedProductRepository repository) {
    return ProductLearner.create(repository);
  }
}
