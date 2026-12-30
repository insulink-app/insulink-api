package de.insulink.api.nutrition.estimate;

import de.insulink.api.database.DatabaseRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface MealPhotoRepository extends DatabaseRepository<MealPhoto, UUID> {
  @Async
  CompletableFuture<Long> countByUserIdAndTakenAtGreaterThan(UUID userId, long takenAfter);

  /** The user's estimates since {@code takenAfter}, without their images. */
  @Async
  @Query("select new de.insulink.api.nutrition.estimate.MealPhotoSummary("
    + "photo.id, photo.name, photo.items) from MealPhoto photo "
    + "where photo.userId = :userId and photo.takenAt > :takenAfter")
  CompletableFuture<List<MealPhotoSummary>> findSummariesOfUserSince(
    @Param("userId") UUID userId, @Param("takenAfter") long takenAfter);
}
