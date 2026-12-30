package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Meal;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/**
 * The model reads the user's earlier photographed meals as text and may revise
 * one of the last hours. What it gets has to be the logged meal beside its
 * estimate, and a revision has to name a meal it was handed and that is still
 * arriving.
 */
final class MealEstimateHistoryTest {
  private static final long NOW = 1_800_000_000_000L;
  private static final long MINUTE = 60_000;
  private static final UUID TOAST = UUID.randomUUID();
  private static final UUID PASTA = UUID.randomUUID();

  private static Meal meal(long minutesAgo, double carbs, UUID photoId, Long splitOf) {
    var photo = photoId == null ? "" : ",\"photo_id\":\"" + photoId + "\"";
    return Meal.create(UUID.randomUUID(), UUID.randomUUID(),
      NOW - minutesAgo * MINUTE, carbs, 120, 4,
      "[{\"name\":\"Toast\",\"unit\":\"g\",\"amount\":140,\"carbs\":" + carbs
        + photo + "}]", false, splitOf);
  }

  private static List<MealPhotoSummary> photos() {
    return List.of(
      new MealPhotoSummary(TOAST, "Toast", "[{\"name\":\"Toast\",\"count\":4,"
        + "\"grams\":100,\"carbs\":48}]"),
      new MealPhotoSummary(PASTA, "Pasta", null));
  }

  private static MealEstimateHistory history(Meal... meals) {
    return MealEstimateHistory.create(List.of(meals), photos(), NOW);
  }

  private static JSONObject claim(String key, double carbs) {
    return new JSONObject().put("meal", key).put("carbs", carbs)
      .put("reason", "The pack shows 35 g a slice.");
  }

  @Test
  void aLineHoldsTheEstimateBesideWhatWasLogged() {
    Assertions.assertEquals("m1 | 35 min ago, recent | Toast | "
        + "estimated: Toast 4 pcs 100 g, 48 g carbs | "
        + "logged 67 g carbs: Toast 140 g, 67 g carbs",
      history(meal(35, 67, TOAST, null)).text());
  }

  @Test
  void theNewestMealComesFirstAndAnOldOneIsNotRecent() {
    var lines = history(meal(60 * 26, 80, PASTA, null), meal(35, 67, TOAST, null))
      .text().split("\n");
    Assertions.assertTrue(lines[0].startsWith("m1 | 35 min ago, recent | Toast"));
    Assertions.assertTrue(lines[1].startsWith("m2 | 26 h ago | Pasta | estimated: -"));
  }

  @Test
  void onlyMealsLoggedFromAKnownPhotoCount() {
    var history = history(meal(10, 40, null, null),
      meal(20, 40, UUID.randomUUID(), null), meal(30, 0, TOAST, NOW));
    Assertions.assertTrue(history.isEmpty());
  }

  @Test
  void onlyTheNewestTenAreKept() {
    var meals = java.util.stream.LongStream.rangeClosed(1, 12)
      .mapToObj(index -> meal(index * 10, 40, TOAST, null)).toArray(Meal[]::new);
    Assertions.assertEquals(10, history(meals).text().split("\n").length);
  }

  @Test
  void aRevisionNeedsAKeyThatWasHandedOut() {
    var history = history(meal(35, 30, TOAST, null));
    Assertions.assertTrue(history.revision(claim("m1", 48), List.of(50.0)).isPresent());
    Assertions.assertTrue(history.revision(claim("m7", 48), List.of(50.0)).isEmpty());
  }

  /** After three hours the carbohydrates have arrived: nothing left to dose. */
  @Test
  void aMealOlderThanThreeHoursIsNotRevised() {
    var history = history(meal(181, 30, TOAST, null));
    Assertions.assertTrue(history.revision(claim("m1", 48), List.of(50.0)).isEmpty());
  }

  @Test
  void aRevisionDownwardsIsKeptToo() {
    var revision = history(meal(35, 60, TOAST, null))
      .revision(claim("m1", 40), List.of(35.0)).orElseThrow();
    Assertions.assertEquals(40, revision.carbs());
    Assertions.assertEquals("The pack shows 35 g a slice.", revision.reason());
  }

  @Test
  void aNegativeOrMissingValueIsNoRevision() {
    var history = history(meal(35, 30, TOAST, null));
    Assertions.assertTrue(history.revision(claim("m1", -5), List.of(-6.0)).isEmpty());
    Assertions.assertTrue(history.revision(
      new JSONObject().put("meal", "m1"), List.of(50.0)).isEmpty());
  }
}
