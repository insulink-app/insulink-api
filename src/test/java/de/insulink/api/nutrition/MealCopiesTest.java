package de.insulink.api.nutrition;

import de.insulink.api.insulin.delivery.PumpDelivery;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/**
 * The shapes a doubled meal log arrives in, taken from a real account: a pump
 * meal stored six times over, and one stored three times as logged (no bolus)
 * and three times with the 0.8 U the pod confirmed four seconds later.
 */
final class MealCopiesTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final long LOGGED_AT = 1_796_025_595_531L;

  private Meal meal(double bolus, boolean byPump) {
    return Meal.create(UUID.randomUUID(), USER_ID, LOGGED_AT, 0, 220, bolus, "[]",
      byPump, null);
  }

  private PumpDelivery dose(double units, long afterMillis, boolean confirmed) {
    return PumpDelivery.create(UUID.randomUUID(), USER_ID, LOGGED_AT + afterMillis,
      "bolus", "app", units, confirmed);
  }

  private List<Double> boluses(List<Meal> meals, PumpDelivery... deliveries) {
    return MealCopies.create(List.of(deliveries)).collapse(meals).stream()
      .map(Meal::bolus).toList();
  }

  private List<Meal> undosedAndDosed() {
    return List.of(meal(0.8, true), meal(0, true), meal(0, true), meal(0.8, true));
  }

  @Test
  void exactCopiesCollapseToOne() {
    var copies = List.of(meal(3, true), meal(3, true), meal(3, true));
    Assertions.assertEquals(List.of(3.0), boluses(copies));
  }

  @Test
  void theConfirmedDoseReplacesTheVersionLoggedBeforeIt() {
    Assertions.assertEquals(List.of(0.8),
      boluses(undosedAndDosed(), dose(0.8, 3_607, true)));
  }

  @Test
  void withoutThePodsConfirmationBothVersionsStay() {
    Assertions.assertEquals(List.of(0.8, 0.0), boluses(undosedAndDosed()));
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(undosedAndDosed(), dose(0.8, 3_607, false)));
  }

  @Test
  void aDoseOfAnotherSizeOrTimeProvesNothing() {
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(undosedAndDosed(), dose(1.0, 3_607, true)));
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(undosedAndDosed(), dose(0.8, -60_000, true)));
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(undosedAndDosed(), dose(0.8, 3_600_000, true)));
  }

  @Test
  void versionsThatDifferBeyondTheBolusBothStay() {
    var meals = List.of(meal(0.8, true), Meal.create(UUID.randomUUID(), USER_ID,
      LOGGED_AT, 20, 220, 0, "[]", true, null));
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(meals, dose(0.8, 3_607, true)));
  }

  @Test
  void anInjectedMealIsNeverResolved() {
    var meals = List.of(meal(0.8, false), meal(0, false));
    Assertions.assertEquals(List.of(0.8, 0.0),
      boluses(meals, dose(0.8, 3_607, true)));
  }
}
