package de.insulink.api.insulin.loop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.UUID;

/**
 * One cycle of the app's automation (loop): the basal rate it decided on, why,
 * the inputs it decided from and whether the rate reached the pod. The app keeps
 * only about a day of these; the account keeps every one, append only.
 *
 * <p>A record of what the automation did, NOT an insulin source: the basal it
 * programmed arrives as {@code BasalEntry} and its micro boluses as pump
 * deliveries, so reading this table as insulin on board would count it twice.
 */
@Entity
@Table(name = "loop_cycles", uniqueConstraints = @UniqueConstraint(
  name = "uq_loop_cycle", columnNames = {"user_id", "cycle_at"}))
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public final class LoopCycle {
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;
  @Column(name = "cycle_at", nullable = false, updatable = false)
  private long cycleAt;
  @Column(name = "units_per_hour", nullable = false, updatable = false)
  private double unitsPerHour;
  @Column(name = "scheduled_units_per_hour", nullable = false, updatable = false)
  private double scheduledUnitsPerHour;
  // The app's LoopReason slug, e.g. "correcting" or "suspendedLow".
  @Column(name = "reason", nullable = false, updatable = false)
  private String reason;
  // False when the automation was off or the pod command failed.
  @Column(name = "delivered", nullable = false, updatable = false)
  private boolean delivered;
  // The app's LoopBound slug of the ceiling that held the rate, if one did.
  @Column(name = "bound_by", updatable = false)
  private String boundBy;
  @Column(name = "mgdl", updatable = false)
  private Integer mgdl;
  @Column(name = "trend_per_minute", updatable = false)
  private Double trendPerMinute;
  @Column(name = "iob_units", nullable = false, updatable = false)
  private double iobUnits;
  @Column(name = "micro_bolus_units", nullable = false, updatable = false)
  private double microBolusUnits;
  @Column(name = "micro_bolus_bound_by", updatable = false)
  private String microBolusBoundBy;
  // The app's ActivityMode slug the cycle decided under.
  @Column(name = "activity", nullable = false, updatable = false)
  private String activity;
}
