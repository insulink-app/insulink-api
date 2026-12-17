package de.insulink.api.nutrition.learned;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface LearnedProductRepository
  extends UserOwnedRepository<LearnedProduct, UUID> {
  @Async
  CompletableFuture<List<LearnedProduct>>
    findByUserIdAndLearnedAtGreaterThanOrderByLearnedAtDesc(
      UUID userId, long learnedAfter);
}
