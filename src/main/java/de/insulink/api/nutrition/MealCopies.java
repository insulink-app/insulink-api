package de.insulink.api.nutrition;

import de.insulink.api.insulin.delivery.PumpDelivery;
import lombok.RequiredArgsConstructor;

import java.util.HashSet;
import java.util.List;

/**
 * Clears the leftovers of doubled meal syncs out of a meal list, and nothing
 * it cannot prove to be a leftover.
 *
 * <p>An exact copy (same time, same values) is always one: the app never logs
 * one meal twice. Two versions at the same time are kept, with one exception
 * that is provably right: a pump meal logged with no bolus and the same meal
 * with the bolus the pod then confirmed, while the pod's own log holds that
 * confirmed dose right after the meal. That pair is what the app writes when a
 * pump dose is recorded onto its meal, so the version without it is outdated.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealCopies {
  private static final long DOSE_WINDOW_MILLIS = 10 * 60_000L;
  private static final double UNIT_TOLERANCE = 0.001;

  private final List<PumpDelivery> deliveries;

  public List<Meal> collapse(List<Meal> meals) {
    var distinct = withoutCopies(meals);
    return distinct.stream().filter(meal -> !outdated(meal, distinct)).toList();
  }

  private List<Meal> withoutCopies(List<Meal> meals) {
    var seen = new HashSet<List<Object>>();
    return meals.stream().filter(meal -> seen.add(meal.content())).toList();
  }

  /** A pump meal without a bolus whose dosed version is also in the list. */
  private boolean outdated(Meal meal, List<Meal> meals) {
    return meal.bolus() == 0 && meal.deliveredByPump()
      && meals.stream().anyMatch(other -> dosedVersionOf(other, meal));
  }

  private boolean dosedVersionOf(Meal dosed, Meal undosed) {
    return dosed.bolus() > 0
      && dosed.contentBesidesBolus().equals(undosed.contentBesidesBolus())
      && deliveries.stream().anyMatch(delivery -> confirms(delivery, dosed));
  }

  /** The pod confirmed exactly this meal's bolus within minutes after it. */
  private boolean confirms(PumpDelivery delivery, Meal dosed) {
    var after = delivery.deliveredAt() - dosed.time();
    return delivery.confirmed() && "bolus".equals(delivery.kind())
      && after >= 0 && after <= DOSE_WINDOW_MILLIS
      && Math.abs(delivery.units() - dosed.bolus()) < UNIT_TOLERANCE;
  }
}
