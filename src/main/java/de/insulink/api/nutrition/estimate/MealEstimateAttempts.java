package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeDailyLimit;

/**
 * Meal estimates a user started in the last day, whatever became of them. A
 * run that was called off or failed has still run the model, so it counts. The
 * ceiling sits above the one on kept estimates, which leaves room for retakes.
 */
public final class MealEstimateAttempts extends ClaudeDailyLimit {
  public static final int MAXIMUM_PER_DAY = 60;

  public MealEstimateAttempts() {
    super(MAXIMUM_PER_DAY);
  }
}
