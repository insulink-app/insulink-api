package de.insulink.api.web.app.health;

import de.insulink.api.health.PulseSample;
import de.insulink.api.health.PulseSampleRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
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
 * The user's granular intraday pulse curve, one row per minute-aligned instant.
 * {@code find} returns the samples oldest first ({@code {t, b}} = recordedAt in
 * epoch millis + bpm): all of them, or with {@code from} and {@code to} (epoch
 * millis, both inclusive) only that span, so the app can pull the window it
 * keeps and fetch an older day on demand instead of the whole curve.
 * {@code sync} merges the pushed samples by {@code recordedAt} (see
 * {@link PulseSampleSync}), inserting new timestamps and updating changed ones
 * without deleting, so the app can push just the live tail incrementally.
 */
@RestController
public final class PulseController extends AppRestController {
  /** Samples in one push. The app holds 90 days at one a minute, 129600 at most. */
  private static final int MAXIMUM_SAMPLES = 250_000;

  private final PulseSampleRepository sampleRepository;

  private PulseController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, PulseSampleRepository sampleRepository
  ) {
    super(authenticationKey, userRepository);
    this.sampleRepository = sampleRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/health/pulse/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findSamples(
    HttpServletRequest request,
    @RequestParam(required = false) Long from,
    @RequestParam(required = false) Long to
  ) {
    var sync = PulseSampleSync.create(sampleRepository);
    return storedBetween(findUserId(request), from, to)
      .thenApply(samples -> samples.stream().map(sync::information).toList())
      .thenApply(samples -> ApiResponse.success(Map.of("samples", samples)));
  }

  /** The user's samples within {@code [from, to]}, or all without both bounds. */
  private CompletableFuture<List<PulseSample>> storedBetween(
    UUID userId, Long from, Long to
  ) {
    if (from == null || to == null) {
      return sampleRepository.findByUserIdOrderByRecordedAt(userId);
    }
    return sampleRepository.findByUserIdAndRecordedAtBetweenOrderByRecordedAt(
      userId, from, to);
  }

  @AppEndpoint
  @RequestMapping(path = "/health/pulse/sync/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> syncSamples(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var userId = findUserId(request);
    var fresh = ApiRequestBody.of(payload, response).getObjectList("samples", MAXIMUM_SAMPLES)
      .stream().map(sample -> sample(userId, sample)).toList();
    return storedWithin(userId, fresh).thenCompose(existing ->
      PulseSampleSync.create(sampleRepository).merge(existing, fresh));
  }

  /**
   * The stored samples in the span the push covers: all a merge compares
   * against. Reading the whole curve per push grew with every minute recorded.
   */
  private CompletableFuture<List<PulseSample>> storedWithin(
    UUID userId, List<PulseSample> fresh
  ) {
    var times = fresh.stream().mapToLong(PulseSample::recordedAt).summaryStatistics();
    return storedBetween(userId, times.getMin(), times.getMax());
  }

  private PulseSample sample(UUID userId, ApiRequestBody entry) {
    return PulseSample.create(
      UUID.randomUUID(), userId, entry.getLong("t"), entry.getInt("b"));
  }
}
