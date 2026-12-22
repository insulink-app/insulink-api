package de.insulink.api.web.app.health;

import de.insulink.api.health.HealthDay;
import de.insulink.api.health.HealthDayRepository;
import de.insulink.api.iterator.AsyncIterator;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The user's Google Health / Health Connect archive (resting heart rate, sleep,
 * blood oxygen, hypnogram) stored one blob per day. {@code find} returns every
 * day oldest first; {@code sync} upserts each pushed day by its date and never
 * deletes one. The app only ever adds or updates days, and a device can hold
 * fewer of them than the account (a fresh install reads one month from Health
 * Connect), so replacing the set erased the history it was meant to restore.
 */
@RestController
public final class HealthDayController extends AppRestController {
  /** Days in one push, one per calendar day: more than a hundred years. */
  private static final int MAXIMUM_DAYS = 40_000;

  private final HealthDayRepository dayRepository;

  private HealthDayController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, HealthDayRepository dayRepository
  ) {
    super(authenticationKey, userRepository);
    this.dayRepository = dayRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/health/days/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findDays(HttpServletRequest request) {
    return dayRepository.findByUserIdOrderByDateKey(findUserId(request))
      .thenApply(days -> days.stream().map(this::information).toList())
      .thenApply(days -> ApiResponse.success(Map.of("days", days)));
  }

  @AppEndpoint
  @RequestMapping(path = "/health/days/sync/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> syncDays(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var userId = findUserId(request);
    var fresh = ApiRequestBody.of(payload, response).getObjectList("days", MAXIMUM_DAYS)
      .stream().map(entry -> day(userId, entry)).toList();
    return AsyncIterator.execute(fresh, dayRepository::upsert)
      .thenApply(_ -> ApiResponse.success());
  }

  private HealthDay day(UUID userId, ApiRequestBody entry) {
    return HealthDay.create(UUID.randomUUID(), userId,
      entry.getString("d"), entry.raw().toString());
  }

  private Map<String, Object> information(HealthDay day) {
    return new JSONObject(day.data()).toMap();
  }
}
