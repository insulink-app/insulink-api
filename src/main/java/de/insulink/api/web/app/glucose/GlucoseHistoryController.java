package de.insulink.api.web.app.glucose;

import de.insulink.api.glucose.GlucoseEntry;
import de.insulink.api.glucose.GlucoseRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The user's stored glucose ({@code {value, time}} = mg/dL + epoch millis): all
 * of it, or with {@code from} and {@code to} (epoch millis, both inclusive) only
 * that span, oldest first, so the app can read a range older than the days it
 * keeps on demand instead of the whole archive.
 */
@RestController
public final class GlucoseHistoryController extends AppRestController {
  private final GlucoseRepository glucoseRepository;

  private GlucoseHistoryController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, GlucoseRepository glucoseRepository
  ) {
    super(authenticationKey, userRepository);
    this.glucoseRepository = glucoseRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/glucose/history/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findGlucoseHistory(
    HttpServletRequest request,
    @RequestParam(required = false) Long from,
    @RequestParam(required = false) Long to
  ) {
    return storedBetween(findUserId(request), from, to)
      .thenApply(entries -> entries.stream()
        .map(this::glucoseEntryInformation).toList())
      .thenApply(entries -> ApiResponse.success(Map.of("entries", entries)));
  }

  /** The user's readings within {@code [from, to]}, or all without both bounds. */
  private CompletableFuture<List<GlucoseEntry>> storedBetween(
    UUID userId, Long from, Long to
  ) {
    if (from == null || to == null) {
      return glucoseRepository.findByUserId(userId);
    }
    return glucoseRepository.findByUserIdAndRecordedAtBetweenOrderByRecordedAt(
      userId, from, to);
  }

  private Map<String, Object> glucoseEntryInformation(GlucoseEntry entry) {
    return Map.of("value", entry.value(), "time", entry.recordedAt());
  }
}
