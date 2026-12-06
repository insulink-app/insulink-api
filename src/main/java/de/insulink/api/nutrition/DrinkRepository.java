package de.insulink.api.nutrition;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface DrinkRepository extends UserOwnedRepository<Drink, UUID> {
  @Async
  CompletableFuture<List<Drink>> findByUserIdOrderByDrinkedAt(UUID userId);

  /**
   * Deletes the user's drinks from {@code since} on: the span a drink sync
   * covers. The app keeps only its newest drinks, so older ones must stay.
   */
  @Async
  @Modifying
  @Transactional
  @Query("delete from Drink drink where drink.userId = :userId and drink.drinkedAt >= :since")
  CompletableFuture<Integer> deleteOfUserSince(
    @Param("userId") UUID userId, @Param("since") long since
  );
}
