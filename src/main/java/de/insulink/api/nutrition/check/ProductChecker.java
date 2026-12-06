package de.insulink.api.nutrition.check;

import de.insulink.api.claude.ClaudeReply;
import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Checks the products an estimate took from the user's food database, after
 * the estimate has answered, so the lookup never delays a meal. One check at a
 * time on its own thread; a product already queued or running is not queued
 * twice, and a full queue drops the rest until the next estimate asks again.
 * A found product's values go into the users' saved products as well.
 */
@RequiredArgsConstructor(staticName = "create")
public final class ProductChecker {
  private static final Logger LOGGER = LoggerFactory.getLogger(ProductChecker.class);
  private static final int MAXIMUM_WAITING = 20;

  private final ClaudeRunnerClient runner;
  private final ProductCheckRepository repository;
  private final ProductRepository products;
  private final ExecutorService queue = new ThreadPoolExecutor(1, 1, 0,
    TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAXIMUM_WAITING));
  private final Set<String> pending = ConcurrentHashMap.newKeySet();

  public void checkLater(Collection<Product> products) {
    products.forEach(this::checkLater);
  }

  private void checkLater(Product product) {
    if (!pending.add(product.barcode())) {
      return;
    }
    try {
      queue.execute(() -> check(product));
    } catch (RejectedExecutionException _) {
      pending.remove(product.barcode());
    }
  }

  private void check(Product product) {
    try {
      var stdout = runner.complete(ProductCheckPrompt.create(product).request());
      ClaudeReply.create(stdout).structuredOutput()
        .map(output -> result(product, output))
        .ifPresent(this::keep);
    } catch (IOException | RuntimeException failure) {
      LOGGER.warn("Product check failed for {}", product.barcode(), failure);
    } finally {
      pending.remove(product.barcode());
    }
  }

  /**
   * Stores the check and, when it found the product, writes its values into
   * every saved product with that barcode, which the apps then pull.
   */
  private void keep(ProductCheck check) {
    repository.save(check).join();
    if (check.found()) {
      products.findByBarcode(check.barcode()).join().stream()
        .map(product -> product.checked(check.carbs(), check.fat(),
          check.protein(), check.kcal()))
        .forEach(product -> products.save(product).join());
    }
  }

  private ProductCheck result(Product product, JSONObject output) {
    return ProductCheck.create(product.barcode(), output.getBoolean("found"),
      output.getDouble("carbs"), output.getDouble("fat"),
      output.getDouble("protein"), output.getDouble("kcal"),
      System.currentTimeMillis());
  }
}
