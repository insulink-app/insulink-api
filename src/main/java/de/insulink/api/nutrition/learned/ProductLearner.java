package de.insulink.api.nutrition.learned;

import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Remembers what an estimate found on the web, per user. Entries older than
 * {@link #KEPT} are no longer handed out, so a changed recipe is looked up again
 * and the new values replace the old row.
 */
@RequiredArgsConstructor(staticName = "create")
public final class ProductLearner {
  private static final Logger LOGGER = LoggerFactory.getLogger(ProductLearner.class);
  private static final Duration KEPT = Duration.ofDays(180);

  private final LearnedProductRepository repository;

  /** The user's learned products, the newest first. */
  public CompletableFuture<List<LearnedProduct>> known(UUID userId) {
    return repository.findByUserIdAndLearnedAtGreaterThanOrderByLearnedAtDesc(
      userId, System.currentTimeMillis() - KEPT.toMillis());
  }

  /**
   * Keeps the plausible ones among {@code webItems}. Returns at once, and a
   * failure is only logged: the meal's answer must not wait for it or fail.
   */
  public void learnLater(UUID userId, List<JSONObject> webItems) {
    var products = webItems.stream()
      .filter(item -> item.optDouble("grams", 0) > 0)
      .map(item -> LearnedProduct.fromItem(userId, item))
      .filter(LearnedProduct::plausible).toList();
    if (products.isEmpty()) {
      return;
    }
    repository.findByUserIdAndLearnedAtGreaterThanOrderByLearnedAtDesc(userId, 0)
      .thenAccept(known -> products.forEach(product -> keep(product, known)))
      .exceptionally(this::logFailure);
  }

  private void keep(LearnedProduct product, List<LearnedProduct> known) {
    var row = known.stream().filter(product::sameProduct).findFirst()
      .map(product::replacing).orElse(product);
    repository.save(row).join();
  }

  private Void logFailure(Throwable failure) {
    LOGGER.warn("Learned products were not kept", failure);
    return null;
  }
}
