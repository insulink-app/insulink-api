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
 * A moment the automation switched itself back to the basal schedule, and why.
 * The app shows only the latest cause until the user re-engages; the account
 * keeps every one, append only.
 */
@Entity
@Table(name = "loop_stops", uniqueConstraints = @UniqueConstraint(
  name = "uq_loop_stop", columnNames = {"user_id", "stopped_at"}))
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public final class LoopStop {
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;
  @Column(name = "stopped_at", nullable = false, updatable = false)
  private long stoppedAt;
  // The app's PodLoopStop slug, e.g. "podUnreachable".
  @Column(name = "cause", nullable = false, updatable = false)
  private String cause;
}
