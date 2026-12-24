package de.insulink.api.medication;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.UUID;

/**
 * A medication other than insulin, as the app plans it. The app's own id is
 * kept in {@code medicationId}: the intake log refers to it, and a pull
 * restores the same identity. {@code phases} is the JSON array the app works
 * with (first day, dose as free text, minutes of the day), since nothing here
 * calculates with a dose. Synced replace-all like the inventory.
 */
@Entity
@Table(name = "medications")
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public final class Medication {
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false)
  private UUID userId;
  @Column(name = "medication_id", nullable = false, updatable = false)
  private String medicationId;
  @Column(name = "name", nullable = false, updatable = false)
  private String name;
  @Column(name = "phases", nullable = false, updatable = false, columnDefinition = "TEXT")
  private String phases;
  @Column(name = "added_at", nullable = false, updatable = false)
  private long addedAt;
  @Column(name = "remind", nullable = false, updatable = false)
  private boolean remind;
  @Column(name = "stopped_at", updatable = false)
  private Long stoppedAt;
  @Column(name = "order_index", nullable = false, updatable = false)
  private int orderIndex;
}
