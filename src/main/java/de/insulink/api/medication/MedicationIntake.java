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
 * What the user noted for one planned dose: taken or skipped, and when. The
 * dose is named by its medication ({@link Medication#medicationId()}), its day
 * in the user's local calendar and its minute of that day. A planned dose
 * without a row is open, never missed: nobody knows.
 */
@Entity
@Table(name = "medication_intakes")
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public final class MedicationIntake {
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false)
  private UUID userId;
  @Column(name = "medication_id", nullable = false, updatable = false)
  private String medicationId;
  @Column(name = "dose_day", nullable = false, updatable = false)
  private String doseDay;
  @Column(name = "dose_minute", nullable = false, updatable = false)
  private int doseMinute;
  @Column(name = "noted_at", nullable = false, updatable = false)
  private long notedAt;
  @Column(name = "skipped", nullable = false, updatable = false)
  private boolean skipped;
}
