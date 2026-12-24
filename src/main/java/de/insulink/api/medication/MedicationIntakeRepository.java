package de.insulink.api.medication;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface MedicationIntakeRepository
  extends UserOwnedRepository<MedicationIntake, UUID> {
  @Async
  CompletableFuture<List<MedicationIntake>> findByUserIdOrderByDoseDayAscDoseMinuteAsc(
    UUID userId
  );
}
