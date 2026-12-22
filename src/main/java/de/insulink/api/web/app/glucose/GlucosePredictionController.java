package de.insulink.api.web.app.glucose;

import de.insulink.api.prediction.PredictionClient;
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
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
public final class GlucosePredictionController extends AppRestController {
  /** The app's widest analysis range, and the most history one request replays. */
  private static final Duration BACKTEST_WINDOW = Duration.ofDays(90);

  private final PredictionClient predictionClient;

  private GlucosePredictionController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, PredictionClient predictionClient
  ) {
    super(authenticationKey, userRepository);
    this.predictionClient = predictionClient;
  }

  /**
   * The predictor pulls the user's glucose history from the DB itself; only
   * the freshest readings the debounced background sync may not have written
   * yet are forwarded ({@link FreshReadings}). Several of them let a client
   * catch up after a sync outage.
   */
  @AppEndpoint
  @RequestMapping(path = "/glucose/predict/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> predictGlucose(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var horizon = parseHorizon(body);
    if (horizon == 0) {
      return ApiResponse.error(1500, "horizon must be 30 or 60").future();
    }
    var readings = FreshReadings.create(body, System.currentTimeMillis()).entries();
    return predictionClient.predict(findUserId(request), readings, horizon)
      .thenApply(this::predictionResponse)
      .exceptionally(_ -> ApiResponse.error(1501, "prediction unavailable"));
  }

  /**
   * Hands back the forecasts the model would have made over a past window, for the
   * app's own accuracy view. A read, like the forecast itself — and a POST for the
   * same reason: the parameters travel in the body.
   */
  @AppEndpoint
  @RequestMapping(path = "/glucose/predict/backtest/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> backtestGlucose(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var horizon = parseHorizon(body);
    if (horizon == 0) {
      return ApiResponse.error(1500, "horizon must be 30 or 60").future();
    }
    return predictionClient.backtest(findUserId(request), horizon,
      parseSince(body), parseUntil(body))
      .thenApply(this::backtestResponse)
      .exceptionally(_ -> ApiResponse.error(1501, "prediction unavailable"));
  }

  /**
   * The window start as epoch ms, floored at 90 days back — the app's widest
   * analysis range, and the ceiling on how much history one request may replay.
   * Null when omitted, which leaves the sidecar its own default window.
   */
  private Long parseSince(ApiRequestBody body) {
    var since = parseBound(body, "since");
    if (since == null) {
      return null;
    }
    return Math.max(since, System.currentTimeMillis() - BACKTEST_WINDOW.toMillis());
  }

  /**
   * The window end as epoch ms, kept between 90 days back and a few minutes
   * ahead of now. Null when omitted.
   */
  private Long parseUntil(ApiRequestBody body) {
    var until = parseBound(body, "until");
    if (until == null) {
      return null;
    }
    var now = System.currentTimeMillis();
    return Math.clamp(until, now - BACKTEST_WINDOW.toMillis(),
      now + FreshReadings.CLOCK_AHEAD.toMillis());
  }

  /** One window bound as epoch ms, null when the app did not send it. */
  private Long parseBound(ApiRequestBody body, String key) {
    return body.has(key) ? body.getLong(key) : null;
  }

  private ApiResponse backtestResponse(JSONObject result) {
    return ApiResponse.success(Map.of(
      "horizon_min", result.getInt("horizon_min"),
      "grid_minutes", result.getInt("grid_minutes"),
      "points", result.getJSONArray("points").toList()
    ));
  }

  /** 30/60 valid (30 also the default when omitted); anything else -> 0 = reject. */
  private int parseHorizon(ApiRequestBody body) {
    if (!body.has("horizon")) {
      return 30;
    }
    var horizon = body.getInt("horizon");
    return horizon == 30 || horizon == 60 ? horizon : 0;
  }

  private ApiResponse predictionResponse(JSONObject result) {
    return ApiResponse.success(Map.of(
      "horizon_min", result.getInt("horizon_min"),
      "generated_at", result.getLong("generated_at"),
      "curve", result.getJSONArray("curve").toList()
    ));
  }
}
