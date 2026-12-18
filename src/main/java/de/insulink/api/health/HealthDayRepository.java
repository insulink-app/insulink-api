package de.insulink.api.health;

import de.insulink.api.database.UserOwnedRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Repository
public interface HealthDayRepository extends UserOwnedRepository<HealthDay, UUID> {
  @Async
  CompletableFuture<List<HealthDay>> findByUserIdOrderByDateKey(UUID userId);

  /**
   * Inserts the day, or replaces the blob of the user's row with the same date.
   * Atomic in Postgres, so two overlapping pushes cannot collide on
   * {@code uq_health_day}.
   */
  @Async
  @Modifying
  @Transactional
  @Query(nativeQuery = true, value = """
    insert into health_days (id, user_id, date_key, data)
    values (:#{#day.id()}, :#{#day.userId()}, :#{#day.dateKey()}, :#{#day.data()})
    on conflict (user_id, date_key) do update set data = excluded.data
    """)
  CompletableFuture<Integer> upsert(@Param("day") HealthDay day);
}
