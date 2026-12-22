package de.insulink.api.nutrition.check;

import de.insulink.api.claude.ClaudeReply;
import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.NutritionFacts;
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
 * Only a product with a retail barcode is looked up. A found product's values
 * go into its owner's saved products as well, never into another account's.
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
    if (!product.hasRetailBarcode() || !pending.add(product.checkKey())) {
      return;
    }
    try {
      queue.execute(() -> check(product));
    } catch (RejectedExecutionException _) {
      pending.remove(product.checkKey());
    }
  }

  private void check(Product product) {
    try {
      var stdout = runner.complete(ProductCheckPrompt.create(product).request());
      ClaudeReply.create(stdout).structuredOutput()
        .map(output -> result(product, output))
        .ifPresent(check -> keep(product, check));
    } catch (IOException | RuntimeException failure) {
      LOGGER.warn("Product check failed for {}", product.barcode(), failure);
    } finally {
      pending.remove(product.checkKey());
    }
  }

  /**
   * Stores the check and, when it found the product, writes its values into
   * the saved products of {@code product}'s owner with that barcode, which
   * their app then pulls.
   */
  private void keep(Product product, ProductCheck check) {
    repository.save(check).join();
    if (check.found()) {
      products.findByUserIdAndBarcode(product.userId(), product.barcode()).join()
        .stream().map(owned -> owned.checked(check.carbs(), check.fat(),
          check.protein(), check.kcal()))
        .forEach(owned -> products.save(owned).join());
    }
  }

  /**
   * The search's answer for {@code product}. Values no real product can have
   * count as not found: the saved values stay, and the product is not
   * searched again.
   */
  private ProductCheck result(Product product, JSONObject output) {
    var carbs = output.getDouble("carbs");
    var fat = output.getDouble("fat");
    var protein = output.getDouble("protein");
    var kcal = output.getDouble("kcal");
    var found = output.getBoolean("found")
      && NutritionFacts.create(carbs, fat, protein, kcal).plausible();
    return ProductCheck.create(product.checkKey(), found, carbs, fat, protein,
      kcal, System.currentTimeMillis());
  }
}
