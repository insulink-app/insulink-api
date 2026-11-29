package de.insulink.api.nutrition.estimate;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The latest step of every running estimate, by user, for the app to poll while
 * it waits, with how long the run has taken and how long it is expected to take
 * ({@link MealEstimateDurations}). Kept in memory: a step is only worth
 * something while its run lasts.
 * ponytail: one api instance, a shared store if the api ever runs twice.
 */
public final class MealEstimateProgress {
  private final Map<UUID, MealEstimateStep> steps = new ConcurrentHashMap<>();
  private final Map<UUID, Long> startedAt = new ConcurrentHashMap<>();
  private final Map<UUID, Boolean> searched = new ConcurrentHashMap<>();
  private final MealEstimateDurations durations = new MealEstimateDurations();
  private final LongSupplier clock;

  public MealEstimateProgress() {
    this(System::currentTimeMillis);
  }

  MealEstimateProgress(LongSupplier clock) {
    this.clock = clock;
  }

  /** Records [step]; the first step of a run also starts its clock. */
  public void report(UUID userId, MealEstimateStep step) {
    steps.put(userId, step);
    startedAt.putIfAbsent(userId, clock.getAsLong());
    if ("searching".equals(step.step())) {
      searched.put(userId, true);
    }
  }

  public Optional<MealEstimateStep> current(UUID userId) {
    return Optional.ofNullable(steps.get(userId));
  }

  /**
   * The step with {@code elapsed_ms} and {@code expected_ms} for the app's
   * progress bar; empty when no run is going.
   */
  public Map<String, Object> information(UUID userId) {
    var step = steps.get(userId);
    var started = startedAt.get(userId);
    if (step == null || started == null) {
      return Map.of();
    }
    var information = new HashMap<>(step.information());
    information.put("elapsed_ms", clock.getAsLong() - started);
    information.put("expected_ms", durations.expectedMillis(searched.containsKey(userId)));
    return information;
  }

  /**
   * Ends the user's run. A run that [succeeded] teaches the expected duration;
   * a failed or cancelled one says nothing about how long a run takes.
   */
  public void finish(UUID userId, boolean succeeded) {
    var started = startedAt.remove(userId);
    var withSearch = searched.remove(userId) != null;
    steps.remove(userId);
    if (succeeded && started != null) {
      durations.record(withSearch, clock.getAsLong() - started);
    }
  }
}
