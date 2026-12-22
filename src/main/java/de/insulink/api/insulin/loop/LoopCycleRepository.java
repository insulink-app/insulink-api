package de.insulink.api.insulin.loop;

import de.insulink.api.database.DatabaseRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface LoopCycleRepository extends DatabaseRepository<LoopCycle, UUID> {
  @Async
  CompletableFuture<List<LoopCycle>> findByUserIdOrderByCycleAt(UUID userId);

  @Async
  CompletableFuture<List<LoopCycle>> findByUserIdAndCycleAtIn(
    UUID userId, Collection<Long> cycleTimes);
}
