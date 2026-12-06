package de.insulink.api.nutrition.check;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.ProductRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ProductCheckModule {
  @Bean
  public ProductChecker productChecker(
    ClaudeRunnerClient runner, ProductCheckRepository repository,
    ProductRepository products
  ) {
    return ProductChecker.create(runner, repository, products);
  }
}
