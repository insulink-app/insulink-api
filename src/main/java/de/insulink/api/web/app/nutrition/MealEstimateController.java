package de.insulink.api.web.app.nutrition;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.nutrition.MealRepository;
import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.ProductRepository;
import de.insulink.api.nutrition.check.ProductCheckRepository;
import de.insulink.api.nutrition.estimate.MealEstimate;
import de.insulink.api.nutrition.estimate.MealEstimateHistory;
import de.insulink.api.nutrition.estimate.MealFoodDatabase;
import de.insulink.api.nutrition.estimate.MealEstimateLimit;
import de.insulink.api.nutrition.estimate.MealEstimateAttempts;
import de.insulink.api.nutrition.estimate.MealImages;
import de.insulink.api.nutrition.estimate.MealEstimateProgress;
import de.insulink.api.nutrition.estimate.MealEstimateRun;
import de.insulink.api.nutrition.estimate.MealEstimateRuns;
import de.insulink.api.nutrition.estimate.MealEstimateStep;
import de.insulink.api.nutrition.estimate.MealPhoto;
import de.insulink.api.nutrition.estimate.MealPhotoEstimator;
import de.insulink.api.nutrition.estimate.MealPhotoRepository;
import de.insulink.api.nutrition.learned.ProductLearner;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Estimates a meal from a photo. The app puts the carbs into the bolus
 * calculator's editable field; nothing here doses or stores a meal. The photo is
 * kept with its raw estimate for documentation.
 */
@RestController
public final class MealEstimateController extends AppRestController {
  private static final Logger LOGGER =
    LoggerFactory.getLogger(MealEstimateController.class);

  private final MealPhotoEstimator estimator;
  private final MealPhotoRepository mealPhotoRepository;
  private final MealEstimateProgress progress;
  private final MealEstimateRuns runs;
  private final MealEstimateAttempts attempts;
  private final ProductRepository productRepository;
  private final ProductCheckRepository productCheckRepository;
  private final ProductLearner productLearner;
  private final AiDecisionRepository decisionRepository;
  private final MealRepository mealRepository;

  private MealEstimateController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, MealPhotoEstimator estimator,
    MealPhotoRepository mealPhotoRepository, MealEstimateProgress progress,
    MealEstimateRuns runs, MealEstimateAttempts attempts,
    ProductRepository productRepository,
    ProductCheckRepository productCheckRepository,
    ProductLearner productLearner, AiDecisionRepository decisionRepository,
    MealRepository mealRepository
  ) {
    super(authenticationKey, userRepository);
    this.estimator = estimator;
    this.mealPhotoRepository = mealPhotoRepository;
    this.progress = progress;
    this.runs = runs;
    this.attempts = attempts;
    this.productRepository = productRepository;
    this.productCheckRepository = productCheckRepository;
    this.productLearner = productLearner;
    this.decisionRepository = decisionRepository;
    this.mealRepository = mealRepository;
  }

  /**
   * Kept estimates per user and day. Each one runs the model on the server's
   * subscription and keeps a photo, so without a ceiling one account could use
   * up both. Runs that kept nothing are bounded by {@link MealEstimateAttempts}.
   */
  private static final int MAXIMUM_ESTIMATES_PER_DAY = 30;

  /**
   * Takes {@code images}, one to ten views of the meal ({@link MealImages}).
   * 1600 for a photo that is not a JPEG within the cap, or too many photos, 1601 when no estimate
   * came, 1603 once the day's estimates or attempts are used up, 1604 when the
   * app called the run off ({@code run_id}, see
   * {@link MealEstimateCancelController}) or a newer photo of the user
   * replaced it, 1605 when the subscription's usage limit refused it ({@code resets_at},
   * epoch ms, when known).
   */
  @AppEndpoint
  @RequestMapping(path = "/nutrition/estimate/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> estimateMeal(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var images = MealImages.fromBody(body);
    if (!images.valid()) {
      LOGGER.warn("Meal photos refused: {} photos, {} bytes",
        images.images().size(), images.totalBytes());
      return ApiResponse.error(1600, "invalid image").future();
    }
    var userId = findUserId(request);
    var dayAgo = System.currentTimeMillis() - Duration.ofDays(1).toMillis();
    return mealPhotoRepository.countByUserIdAndTakenAtGreaterThan(userId, dayAgo)
      .thenCompose(today -> usedUp(userId, today) ?
        ApiResponse.error(1603, "daily limit reached").future() :
        foods(userId).thenCombine(history(userId), (foods, history) ->
            estimateMeal(userId, images, body.getString("language", 2), foods,
              history, runId(body)))
          .thenCompose(answer -> answer));
  }

  /**
   * Whether the user's day is used up, by kept estimates or by attempts. Asking
   * counts this attempt, before anything is queued.
   */
  private boolean usedUp(UUID userId, long keptToday) {
    return keptToday >= MAXIMUM_ESTIMATES_PER_DAY
      || !attempts.tryAcquire(userId, System.currentTimeMillis());
  }

  /**
   * The user's products, each with the web check of its values if one ran, and
   * what earlier estimates found online.
   */
  private CompletableFuture<MealFoodDatabase> foods(UUID userId) {
    return productRepository.findByUserIdOrderByOrderIndex(userId)
      .thenCompose(products -> productCheckRepository.findByCheckKeyIn(
          products.stream().map(Product::checkKey).toList())
        .thenCombine(productLearner.known(userId), (checks, learned) ->
          MealFoodDatabase.create(products, checks, learned)));
  }

  /**
   * The user's last photographed meals: what was logged, beside the estimate
   * each was logged from.
   * ponytail: reads every meal and estimate of the reach to pick ten; a join
   * on the photo id if an account's month ever weighs on an estimate.
   */
  private CompletableFuture<MealEstimateHistory> history(UUID userId) {
    var now = System.currentTimeMillis();
    var since = now - MealEstimateHistory.REACH.toMillis();
    return mealRepository.findByUserIdAndTimeGreaterThan(userId, since)
      .thenCombine(mealPhotoRepository.findSummariesOfUserSince(userId, since),
        (meals, photos) -> MealEstimateHistory.create(meals, photos, now));
  }

  /** The app's id for this run; empty from an app too old to cancel one. */
  private String runId(ApiRequestBody body) {
    return body.has("run_id") ? body.getString("run_id", 64) : "";
  }

  /**
   * The step the user's running estimate is at ({@code step}, {@code detail})
   * with {@code elapsed_ms} and {@code expected_ms}, polled by the app while it
   * waits; nothing when none runs.
   */
  @AppEndpoint
  @RequestMapping(path = "/nutrition/estimate/progress/", method = RequestMethod.GET)
  public ApiResponse estimateProgress(HttpServletRequest request) {
    return ApiResponse.success(progress.information(findUserId(request)));
  }

  private CompletableFuture<ApiResponse> estimateMeal(
    UUID userId, MealImages images, String language, MealFoodDatabase foods,
    MealEstimateHistory history, String runId
  ) {
    progress.report(userId, MealEstimateStep.looking());
    var run = runs.open(userId, runId);
    return estimator.estimate(userId, images, language, foods, history, run,
        step -> progress.report(userId, step))
      .whenComplete((estimate, failure) -> finish(userId, run, failure == null))
      .thenCompose(estimate -> keep(userId, images, estimate)
        .thenApply(photo -> estimateResponse(photo, estimate)))
      .exceptionally(failure -> estimateFailed(run, failure));
  }

  private void finish(UUID userId, MealEstimateRun run, boolean succeeded) {
    progress.finish(userId, succeeded);
    runs.close(userId, run);
  }

  /**
   * Logs why there is no estimate (the CLI's answer, or the database refusing
   * the photo) and answers 1601. The app can only say that it failed, so the
   * reason has to be in the server log. A run the app called off is no failure
   * and answers 1604, to an app that no longer listens. A usage limit answers
   * 1605 with its reset, so the app can say when to try again.
   */
  private ApiResponse estimateFailed(MealEstimateRun run, Throwable failure) {
    if (run.cancelled()) {
      return ApiResponse.error(1604, "estimate cancelled");
    }
    var cause = failure instanceof CompletionException ? failure.getCause() : failure;
    if (cause instanceof MealEstimateLimit limit) {
      LOGGER.warn("Meal photo estimate refused: {}", limit.getMessage());
      return ApiResponse.error(1605, "usage limit reached")
        .expand(limit.information());
    }
    LOGGER.error("Meal photo estimate failed", failure);
    return ApiResponse.error(1601, "estimate unavailable");
  }

  /**
   * Stores the first image with the estimate, and the estimate with every run
   * in the log of AI judgements under the photo's id: the app reports what it
   * dosed against the {@code photo_id} it already keeps. An estimate that
   * cannot be logged is not answered.
   */
  private CompletableFuture<MealPhoto> keep(
    UUID userId, MealImages images, MealEstimate estimate
  ) {
    return mealPhotoRepository.generateAvailableId(UUID::randomUUID)
      .thenCompose(id -> mealPhotoRepository.save(
        MealPhoto.of(id, userId, images, estimate)))
      .thenCompose(photo -> decisionRepository.save(AiDecision.of(photo.id(),
          userId, AiDecision.MEAL_ESTIMATE, estimate.origin(), estimate.advice()))
        .thenApply(_ -> photo));
  }

  /**
   * The estimate plus the stored photo's {@code photo_id}, which the app keeps on
   * the meal entry so the photo can be opened again from the meal log, and the
   * {@code revisions} of earlier meals, which are not stored with the photo.
   */
  private ApiResponse estimateResponse(MealPhoto photo, MealEstimate estimate) {
    return ApiResponse.success(photo.estimate().information())
      .expand(Map.of("photo_id", photo.id().toString(),
        "revisions", estimate.revisionsInformation()));
  }
}
