package de.insulink.api.nutrition;

import lombok.RequiredArgsConstructor;

/**
 * Carbohydrates, fat and protein in grams and the energy in kcal of 100 g or
 * ml of a food, as a web lookup reported them.
 */
@RequiredArgsConstructor(staticName = "create")
public final class NutritionFacts {
  /** How far the energy may be off the one its nutrients add up to. */
  private static final double ENERGY_TOLERANCE = 0.3;
  /** Nearly energy-free products miss any share, so this many kcal are fine. */
  private static final double ENERGY_SLACK = 15;

  private final double carbs;
  private final double fat;
  private final double protein;
  private final double kcal;

  /**
   * Whether the values can be a real product's. They end up in every later
   * estimate and so in a dose, so a misread label (per piece instead of per
   * 100 g, kJ instead of kcal) is better looked up again than kept.
   */
  public boolean plausible() {
    var energy = 4 * carbs + 4 * protein + 9 * fat;
    return Double.isFinite(energy) && carbs >= 0 && fat >= 0 && protein >= 0
      && carbs + fat + protein <= 100
      && Math.abs(energy - kcal) <= Math.max(ENERGY_SLACK, ENERGY_TOLERANCE * energy);
  }
}
