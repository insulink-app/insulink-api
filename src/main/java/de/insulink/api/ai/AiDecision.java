package de.insulink.api.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One judgement an AI model gave a user, and what became of it
 * ({@code docs/AI_DECISIONS.md}). A judgement can reach a dose: the photo
 * estimate sets a meal's carbohydrates and can switch a split bolus on, the
 * settings review proposes therapy values. So each is written down before it
 * is answered: when, by which model and prompt, and {@code advice}, everything
 * the model said as JSON, the dropped runs included.
 *
 * {@code outcome} and {@code applied} are what the app reports afterwards and
 * stay null until it does: a judgement nobody reported on was not acted on as
 * far as this record knows. {@code applied} only grows: it is the JSON array
 * of every report, each with its own outcome and time, and {@code outcome} is
 * the latest. A settings review is adopted row by row, and no tap may write
 * over the one before. Times are epoch milliseconds.
 */
@Entity
@Table(name = "ai_decisions",
  indexes = @Index(name = "ai_decisions_user_at", columnList = "user_id, at"))
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiDecision {
  public static final String MEAL_ESTIMATE = "meal_estimate";
  public static final String SETTINGS_REVIEW = "settings_review";
  /**
   * Applied without the user choosing it, taken as proposed, taken with other
   * values, or not taken.
   */
  private static final Set<String> OUTCOMES =
    Set.of("automatic", "accepted", "changed", "discarded");
  /** Room for every row of a review adopted one by one; past it nothing is added. */
  private static final int MAXIMUM_APPLIED_LENGTH = 16000;

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;
  @Column(name = "at", nullable = false, updatable = false)
  private long at;
  @Column(name = "kind", nullable = false, updatable = false)
  private String kind;
  @Column(name = "model", updatable = false)
  private String model;
  @Column(name = "prompt_version", updatable = false)
  private String promptVersion;
  @Column(name = "advice", nullable = false, updatable = false, columnDefinition = "TEXT")
  private String advice;
  @Column(name = "outcome")
  private String outcome;
  @Column(name = "applied", columnDefinition = "TEXT")
  private String applied;
  @Column(name = "decided_at")
  private Long decidedAt;

  /** A fresh judgement, not yet acted on. {@code origin} may be unknown. */
  public static AiDecision of(UUID id, UUID userId, String kind, AiOrigin origin,
    JSONObject advice) {
    var known = Optional.ofNullable(origin);
    return new AiDecision(id, userId, System.currentTimeMillis(), kind,
      known.map(AiOrigin::model).orElse(null),
      known.map(AiOrigin::promptVersion).orElse(null), advice.toString(),
      null, null, null);
  }

  /** Whether {@code outcome} with {@code values} is a report this record takes. */
  public boolean takes(String outcome, JSONObject values) {
    return OUTCOMES.contains(outcome)
      && reports().toString().length() + values.toString().length()
        <= MAXIMUM_APPLIED_LENGTH;
  }

  /** Adds a report of what became of the judgement, with the values used. */
  public AiDecision decide(String outcome, JSONObject values) {
    this.decidedAt = System.currentTimeMillis();
    this.outcome = outcome;
    this.applied = reports().put(new JSONObject().put("at", decidedAt)
      .put("outcome", outcome).put("values", values)).toString();
    return this;
  }

  private JSONArray reports() {
    return new JSONArray(applied == null ? "[]" : applied);
  }

  /** The snake_case fields, advice and the reports as nested values. */
  public Map<String, Object> information() {
    var information = new HashMap<String, Object>();
    information.put("id", id.toString());
    information.put("at", at);
    information.put("kind", kind);
    information.put("model", model);
    information.put("prompt_version", promptVersion);
    information.put("advice", new JSONObject(advice).toMap());
    information.put("outcome", outcome);
    information.put("applied", reports().toList());
    information.put("decided_at", decidedAt);
    return information;
  }
}
