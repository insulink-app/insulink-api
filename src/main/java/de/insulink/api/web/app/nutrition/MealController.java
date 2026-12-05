package de.insulink.api.web.app.nutrition;

import de.insulink.api.database.UserCollection;
import de.insulink.api.nutrition.Meal;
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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The user's meal log. {@code find} returns the meals oldest first; {@code sync}
 * replaces the set with the app's complete current list.
 */
@RestController
public final class MealController extends AppRestController {
  private final MealRepository mealRepository;

  private MealController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, MealRepository mealRepository
  ) {
    super(authenticationKey, userRepository);
    this.mealRepository = mealRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/nutrition/meals/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findMeals(HttpServletRequest request) {
    return mealRepository.findByUserIdOrderByTime(findUserId(request))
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
    var fresh = ApiRequestBody.of(payload, response).getObjectList("meals")
      .stream().map(entry -> meal(userId, entry)).toList();
    return UserCollection.create(mealRepository).replace(userId, withoutCopies(fresh));
  }

  /**
   * Keeps the first of meals that match in time and every value. The app never
   * logs one meal twice, so an exact copy is always a leftover of an earlier
   * doubled sync; dropping it here clears those leftovers the next time the
   * app pushes. Meals at the same time that differ in a value are both kept,
   * since only the user can tell which one is right.
   */
  private List<Meal> withoutCopies(List<Meal> meals) {
    var seen = new HashSet<List<Object>>();
    return meals.stream().filter(meal -> seen.add(meal.content())).toList();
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
