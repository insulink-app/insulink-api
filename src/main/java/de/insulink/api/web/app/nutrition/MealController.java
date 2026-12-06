package de.insulink.api.web.app.nutrition;

import de.insulink.api.database.UserCollection;
import de.insulink.api.insulin.delivery.PumpDeliveryRepository;
import de.insulink.api.nutrition.Meal;
import de.insulink.api.nutrition.MealCopies;
import de.insulink.api.nutrition.MealRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.JSONArray;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The user's meal log. {@code find} returns the meals oldest first; {@code sync}
 * replaces the meals the app names (its meals plus the {@code removed} log
 * times), or for older app builds the span from its oldest meal on, so the
 * older meals the app no longer holds stay. Both pass the meals through
 * {@link MealCopies}, so an account doubled by earlier overlapping syncs is
 * read back clean and stored clean on the app's next push.
 */
@RestController
public final class MealController extends AppRestController {
  private final MealRepository mealRepository;
  private final PumpDeliveryRepository deliveryRepository;

  private MealController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, MealRepository mealRepository,
    PumpDeliveryRepository deliveryRepository
  ) {
    super(authenticationKey, userRepository);
    this.mealRepository = mealRepository;
    this.deliveryRepository = deliveryRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/nutrition/meals/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findMeals(HttpServletRequest request) {
    var userId = findUserId(request);
    return mealRepository.findByUserIdOrderByTime(userId)
      .thenCombine(deliveryRepository.findByUserIdOrderByDeliveredAt(userId),
        (meals, deliveries) -> MealCopies.create(deliveries).collapse(meals))
      .thenApply(meals -> meals.stream().map(this::information).toList())
      .thenApply(meals -> ApiResponse.success(Map.of("meals", meals)));
  }

  @AppEndpoint
  @RequestMapping(path = "/nutrition/meals/sync/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> syncMeals(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var userId = findUserId(request);
    var body = ApiRequestBody.of(payload, response);
    var fresh = body.getObjectList("meals")
      .stream().map(entry -> meal(userId, entry)).toList();
    return deliveryRepository.findByUserIdOrderByDeliveredAt(userId)
      .thenApply(deliveries -> MealCopies.create(deliveries).collapse(fresh))
      .thenCompose(kept -> body.has("removed")
        ? replaceNamed(userId, kept, removedTimes(body)) : replaceSpan(userId, kept));
  }

  /**
   * Replaces exactly the meals the push names: the times it holds plus the
   * times it reports deleted ({@code removed}). Nothing else is touched, so a
   * phone holding only its newest meals, or a stale one, cannot delete history.
   */
  private CompletableFuture<ApiResponse> replaceNamed(
    UUID userId, List<Meal> kept, Set<Long> removed
  ) {
    var named = new HashSet<>(removed);
    kept.forEach(meal -> named.add(meal.time()));
    return UserCollection.create(mealRepository).replace(userId,
      () -> mealRepository.deleteOfUserAtTimes(userId, named), kept);
  }

  private Set<Long> removedTimes(ApiRequestBody body) {
    var removed = body.raw().getJSONArray("removed");
    var times = new HashSet<Long>();
    for (var index = 0; index < removed.length(); index++) {
      times.add(removed.getLong(index));
    }
    return times;
  }

  /**
   * Replaces the user's meals from the oldest pushed one on, for app builds
   * that do not send {@code removed} yet. An empty push
   * deletes nothing: it cannot say which span it covers, and a phone that has
   * lost its log must not wipe the account's.
   */
  private CompletableFuture<ApiResponse> replaceSpan(UUID userId, List<Meal> kept) {
    var since = kept.stream().mapToLong(Meal::time).min().orElse(Long.MAX_VALUE);
    return UserCollection.create(mealRepository).replace(userId,
      () -> mealRepository.deleteOfUserSince(userId, since), kept);
  }

  private Meal meal(UUID userId, ApiRequestBody entry) {
    return Meal.create(UUID.randomUUID(), userId, entry.getLong("time"),
      entry.getDouble("carbs"), entry.getInt("glucose"), entry.getDouble("bolus"),
      entry.raw().getJSONArray("entries").toString(),
      entry.has("delivered_by_pump") && entry.getBoolean("delivered_by_pump"),
      entry.has("split_of") ? entry.getLong("split_of") : null);
  }

  /**
   * The meal in the app's own shape. The two optional fields are written only
   * when set, exactly as the app writes them, because the app recognises a
   * pulled meal as one it already holds by comparing that JSON.
   */
  private Map<String, Object> information(Meal meal) {
    var information = new HashMap<String, Object>(Map.of("time", meal.time(),
      "carbs", meal.carbs(), "glucose", meal.glucose(), "bolus", meal.bolus(),
      "entries", new JSONArray(meal.entries()).toList()));
    if (meal.deliveredByPump()) {
      information.put("delivered_by_pump", true);
    }
    if (meal.splitOf() != null) {
      information.put("split_of", meal.splitOf());
    }
    return information;
  }
}
