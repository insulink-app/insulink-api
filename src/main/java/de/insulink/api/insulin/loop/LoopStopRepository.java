package de.insulink.api.insulin.loop;

import de.insulink.api.database.DatabaseRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface LoopStopRepository extends DatabaseRepository<LoopStop, UUID> {
  @Async
  CompletableFuture<List<LoopStop>> findByUserIdOrderByStoppedAt(UUID userId);

  @Async
  CompletableFuture<List<LoopStop>> findByUserIdAndStoppedAtIn(
    UUID userId, Collection<Long> stopTimes);
}
