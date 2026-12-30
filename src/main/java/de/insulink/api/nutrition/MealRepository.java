package de.insulink.api.nutrition;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface MealRepository extends UserOwnedRepository<Meal, UUID> {
  @Async
  CompletableFuture<List<Meal>> findByUserIdOrderByTime(UUID userId);

  /** The user's meals logged after {@code after} (epoch ms). */
  @Async
  CompletableFuture<List<Meal>> findByUserIdAndTimeGreaterThan(UUID userId, long after);

  /**
   * Deletes the user's meals logged at or after {@code since}: the span a meal
   * sync covers. The app holds only its newest meals, so a sync must not touch
   * the older ones it no longer has.
   */
  @Async
  @Modifying
  @Transactional
  @Query("delete from Meal meal where meal.userId = :userId and meal.time >= :since")
  CompletableFuture<Integer> deleteOfUserSince(
    @Param("userId") UUID userId, @Param("since") long since
  );

  /**
   * Deletes the user's meals logged at exactly one of {@code times}: the meals
   * a sync that names its deletions replaces, and nothing else.
   */
  @Async
  @Modifying
  @Transactional
  @Query("delete from Meal meal where meal.userId = :userId and meal.time in :times")
  CompletableFuture<Integer> deleteOfUserAtTimes(
    @Param("userId") UUID userId, @Param("times") Collection<Long> times
  );
}
