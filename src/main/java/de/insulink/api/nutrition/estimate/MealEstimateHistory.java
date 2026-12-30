package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Meal;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The user's last photographed meals as a text block for the estimate, each
 * with what was estimated then and what the user logged after correcting it.
 * People often eat the same meal again, and a corrected weight is a better
 * anchor for it than a typical portion. Text only, never the earlier photos:
 * they would multiply the tokens of every run.
 *
 * It also checks the model's revisions of these meals ({@link #revision}):
 * a new photo can show that a meal of the last hours was something else.
 * ponytail: the newest {@link #MAXIMUM} meals whatever they were; a match by
 * food name against the photo if ten ever stop covering what recurs.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class MealEstimateHistory {
  /** How far back a logged meal still counts as something the user eats. */
  public static final Duration REACH = Duration.ofDays(30);
  private static final int MAXIMUM = 10;

  private final List<EarlierMeal> meals;

  /**
   * The newest {@link #MAXIMUM} of {@code meals} that were logged from a photo
   * among {@code photos}, keyed m1 (the newest) upwards. The later parts of a
   * split bolus are left out: they repeat their meal.
   */
  public static MealEstimateHistory create(
    List<Meal> meals, List<MealPhotoSummary> photos, long now
  ) {
    Map<UUID, MealPhotoSummary> byId = photos.stream().collect(Collectors.toMap(
      MealPhotoSummary::id, Function.identity(), (first, second) -> first));
    var logged = meals.stream()
      .filter(meal -> meal.splitOf() == null)
      .filter(meal -> meal.photoId().filter(byId::containsKey).isPresent())
      .sorted(Comparator.comparingLong(Meal::time).reversed())
      .limit(MAXIMUM).toList();
    return new MealEstimateHistory(IntStream.range(0, logged.size())
      .mapToObj(index -> EarlierMeal.create("m" + (index + 1), logged.get(index),
        byId.get(logged.get(index).photoId().orElseThrow()), now))
      .toList());
  }

  public static MealEstimateHistory empty() {
    return new MealEstimateHistory(List.of());
  }

  public boolean isEmpty() {
    return meals.isEmpty();
  }

  /** One line per meal, see {@link EarlierMeal#line()}. */
  public String text() {
    return meals.stream().map(EarlierMeal::line).collect(Collectors.joining("\n"));
  }

  /**
   * The checked revision behind a model's {@code claim} ({@code meal},
   * {@code carbs}, {@code reason}), or none: a key that was never handed out,
   * or a revision {@link EarlierMeal#revision} does not let through.
   */
  public Optional<MealRevision> revision(
    JSONObject claim, List<Double> secondOpinions
  ) {
    return meals.stream()
      .filter(meal -> meal.key().equals(claim.optString("meal")))
      .findFirst()
      .flatMap(meal -> meal.revision(claim.optDouble("carbs"),
        claim.optString("reason"), secondOpinions));
  }
}
