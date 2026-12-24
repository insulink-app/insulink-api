package de.insulink.api.medication;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface MedicationRepository extends UserOwnedRepository<Medication, UUID> {
  @Async
  CompletableFuture<List<Medication>> findByUserIdOrderByOrderIndex(UUID userId);
}
