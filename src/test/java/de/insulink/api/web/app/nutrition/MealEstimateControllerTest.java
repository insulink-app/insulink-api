package de.insulink.api.web.app.nutrition;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.ai.AiOrigin;
import de.insulink.api.nutrition.estimate.MealEstimate;
import de.insulink.api.nutrition.estimate.MealEstimateItem;
import de.insulink.api.nutrition.estimate.MealEstimateLimit;
import de.insulink.api.nutrition.estimate.MealEstimateAttempts;
import de.insulink.api.nutrition.estimate.MealEstimateProgress;
import de.insulink.api.nutrition.estimate.MealEstimateRun;
import de.insulink.api.nutrition.estimate.MealEstimateRuns;
import de.insulink.api.nutrition.estimate.MealEstimateStep;
import de.insulink.api.nutrition.estimate.MealImages;
import de.insulink.api.nutrition.estimate.MealPhoto;
import de.insulink.api.nutrition.estimate.MealRevision;
import de.insulink.api.nutrition.estimate.MealPhotoEstimator;
import de.insulink.api.nutrition.estimate.MealPhotoRepository;
import de.insulink.api.nutrition.MealRepository;
import de.insulink.api.nutrition.ProductRepository;
import de.insulink.api.nutrition.check.ProductCheckRepository;
import de.insulink.api.nutrition.learned.ProductLearner;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The estimate itself comes from the CLI; this endpoint owns the edge: only a
 * JPEG gets through, the photo is kept with its estimate against the user, and a
 * CLI that gave nothing becomes an error code rather than a plate of zeros.
 */
@AppControllerTest(MealEstimateController.class)
final class MealEstimateControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID PHOTO_ID = UUID.randomUUID();
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private MealPhotoEstimator estimator;
  @MockitoBean
  private MealPhotoRepository mealPhotoRepository;
  @MockitoBean
  private MealEstimateProgress progress;
  @MockitoBean
  private MealEstimateRuns runs;
  @MockitoBean
  private MealEstimateAttempts attempts;
  @MockitoBean
  private ProductRepository productRepository;
  @MockitoBean
  private ProductCheckRepository productCheckRepository;
  @MockitoBean
  private ProductLearner productLearner;
  @MockitoBean
  private AiDecisionRepository decisionRepository;
  @MockitoBean
  private MealRepository mealRepository;
  private final MealEstimateRun run = MealEstimateRun.create("run");

  @BeforeEach
  void stubStorage() {
    Mockito.when(mealPhotoRepository.generateAvailableId(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(PHOTO_ID));
    Mockito.when(mealPhotoRepository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    Mockito.when(decisionRepository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    estimatesToday(0L);
    Mockito.when(attempts.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(true);
    Mockito.when(productRepository.findByUserIdOrderByOrderIndex(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(productCheckRepository.findByCheckKeyIn(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(productLearner.known(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(runs.open(Mockito.eq(USER_ID), Mockito.any())).thenReturn(run);
    Mockito.when(mealRepository.findByUserIdAndTimeGreaterThan(
        Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(mealPhotoRepository.findSummariesOfUserSince(
        Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
  }

  private void estimatesToday(long count) {
    Mockito.when(mealPhotoRepository.countByUserIdAndTakenAtGreaterThan(
        Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(count));
  }

  private void estimatorAnswers(CompletableFuture<MealEstimate> answer) {
    Mockito.when(estimator.estimate(Mockito.eq(USER_ID), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(answer);
  }

  private ResultActions send(byte[] image) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/nutrition/estimate/")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content(new JSONObject()
        .put("image", Base64.getEncoder().encodeToString(image))
        .put("language", "de").toString()));
  }

  @Test
  void theEstimateIsReturnedAndThePhotoKeptForTheUser() throws Exception {
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Spaghetti", List.of(
        MealEstimateItem.create("Spaghetti", 0, 350, 72, 14, 18, 490, "estimate")))));
    send(JPEG)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.name").value("Spaghetti"))
      .andExpect(jsonPath("$.carbs").value(72.0))
      .andExpect(jsonPath("$.photo_id").value(PHOTO_ID.toString()))
      .andExpect(jsonPath("$.items[0].name").value("Spaghetti"))
      .andExpect(jsonPath("$.items[0].source").value("estimate"));
    var saved = ArgumentCaptor.forClass(MealPhoto.class);
    Mockito.verify(mealPhotoRepository).save(saved.capture());
    Assertions.assertEquals(USER_ID, saved.getValue().userId());
    Assertions.assertArrayEquals(JPEG, saved.getValue().image());
    Assertions.assertEquals(72, saved.getValue().carbs());
  }

  /**
   * A revision of an earlier meal is not stored with the photo, so it has to
   * reach the answer from the estimate itself.
   */
  @Test
  void aRevisionOfAnEarlierMealIsAnswered() throws Exception {
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Toast", List.of(
          MealEstimateItem.create("Toast", 2, 50, 24, 2, 4, 130, "packaging")))
        .withRevisions(List.of(new MealRevision("earlier-photo", 1700L, "Toast",
          30, 48, "The pack shows 35 g a slice.")))));
    send(JPEG)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.revisions[0].photo_id").value("earlier-photo"))
      .andExpect(jsonPath("$.revisions[0].time").value(1700))
      .andExpect(jsonPath("$.revisions[0].logged_carbs").value(30.0))
      .andExpect(jsonPath("$.revisions[0].carbs").value(48.0));
  }

  @Test
  void anEstimateWithoutRevisionsAnswersAnEmptyList() throws Exception {
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Reis", List.of(
        MealEstimateItem.create("Reis", 0, 300, 84, 1, 7, 390, "estimate")))));
    send(JPEG)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.revisions").isEmpty());
  }

  @Test
  void theEstimateIsLoggedUnderThePhotoIdWithItsOriginAndRuns() throws Exception {
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Reis", List.of(
          MealEstimateItem.create("Reis", 0, 300, 84, 1, 7, 390, "estimate")))
        .withOrigin(new AiOrigin("claude-opus", "abc123"))
        .withRuns("[{\"answered\":true,\"carbs\":84.0},{\"answered\":false}]")));
    send(JPEG).andExpect(status().isOk());
    var logged = ArgumentCaptor.forClass(AiDecision.class);
    Mockito.verify(decisionRepository).save(logged.capture());
    var information = logged.getValue().information();
    Assertions.assertEquals(PHOTO_ID.toString(), information.get("id"));
    Assertions.assertEquals("meal_estimate", information.get("kind"));
    Assertions.assertEquals("claude-opus", information.get("model"));
    Assertions.assertEquals("abc123", information.get("prompt_version"));
    Assertions.assertNull(information.get("outcome"));
    var advice = (Map<?, ?>) information.get("advice");
    Assertions.assertEquals(2, ((List<?>) advice.get("runs")).size());
  }

  @Test
  void anEstimateThatCannotBeLoggedIsNotAnswered() throws Exception {
    Mockito.when(decisionRepository.save(Mockito.any()))
      .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Reis", List.of(
        MealEstimateItem.create("Reis", 0, 300, 84, 1, 7, 390, "estimate")))));
    send(JPEG).andExpect(jsonPath("$.error.code").value(1601));
  }

  @Test
  void anImageThatIsNotAJpegNeverReachesTheEstimator() throws Exception {
    send(new byte[]{0x01, 0x02, 0x03, 0x04})
      .andExpect(jsonPath("$.error.code").value(1600));
    Mockito.verifyNoInteractions(estimator);
  }

  /** The model runs on the server's subscription; one account cannot use it up. */
  @Test
  void theDailyLimitStopsFurtherEstimatesBeforeTheEstimatorRuns() throws Exception {
    estimatesToday(30L);
    send(JPEG).andExpect(jsonPath("$.error.code").value(1603));
    Mockito.verifyNoInteractions(estimator);
  }

  /**
   * A run that was called off or failed keeps no photo, but it has run the
   * model all the same, so attempts have a ceiling of their own.
   */
  @Test
  void usedUpAttemptsStopFurtherEstimatesBeforeTheEstimatorRuns() throws Exception {
    Mockito.when(attempts.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(false);
    send(JPEG).andExpect(jsonPath("$.error.code").value(1603));
    Mockito.verifyNoInteractions(estimator);
  }

  @Test
  void anInvalidImageCostsNoAttempt() throws Exception {
    send(new byte[]{0x01, 0x02, 0x03, 0x04})
      .andExpect(jsonPath("$.error.code").value(1600));
    Mockito.verifyNoInteractions(attempts);
  }

  /** The app says when the subscription frees up again. */
  @Test
  void aUsageLimitAnswersWithItsReset() throws Exception {
    estimatorAnswers(CompletableFuture.failedFuture(
      new MealEstimateLimit(1763650800000L)));
    send(JPEG)
      .andExpect(jsonPath("$.error.code").value(1605))
      .andExpect(jsonPath("$.resets_at").value(1763650800000L));
  }

  @Test
  void aFailedEstimateIsAnErrorAndStoresNothing() throws Exception {
    estimatorAnswers(CompletableFuture.failedFuture(new IllegalStateException()));
    send(JPEG).andExpect(jsonPath("$.error.code").value(1601));
    Mockito.verify(mealPhotoRepository, Mockito.never()).save(Mockito.any());
  }

  /** The app has moved on; a run it called off is no failure. */
  @Test
  void aCancelledRunAnswersCancelledAndIsForgotten() throws Exception {
    run.cancel();
    estimatorAnswers(CompletableFuture.failedFuture(new IllegalStateException()));
    send(JPEG).andExpect(jsonPath("$.error.code").value(1604));
    Mockito.verify(runs).close(USER_ID, run);
  }

  /** The app polls this while it waits, so the step has to outlive no run. */
  @Test
  void aRunReportsItsFirstStepAndFinishesItsProgress() throws Exception {
    estimatorAnswers(CompletableFuture.failedFuture(new IllegalStateException()));
    send(JPEG);
    Mockito.verify(progress).report(Mockito.eq(USER_ID), Mockito.any());
    Mockito.verify(progress).finish(USER_ID, false);
  }

  @Test
  void theProgressAnswersTheCurrentStepAndItsTiming() throws Exception {
    Mockito.when(progress.information(USER_ID)).thenReturn(Map.of(
      "step", "searching", "detail", "Kinder Country nutrition",
      "elapsed_ms", 4_000L, "expected_ms", 45_000L));
    mockMvc.perform(get("/nutrition/estimate/progress/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.step").value("searching"))
      .andExpect(jsonPath("$.detail").value("Kinder Country nutrition"))
      .andExpect(jsonPath("$.expected_ms").value(45_000));
  }

  private ResultActions sendBoth(byte[] top, byte[] front) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/nutrition/estimate/")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content(new JSONObject()
        .put("images", new JSONArray()
          .put(Base64.getEncoder().encodeToString(top))
          .put(Base64.getEncoder().encodeToString(front)))
        .put("language", "de").toString()));
  }

  /** Two views go to the model together; the one from above is kept. */
  @Test
  void twoPhotosAreEstimatedTogetherAndTheTopOneKept() throws Exception {
    var front = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x07};
    estimatorAnswers(CompletableFuture.completedFuture(
      MealEstimate.create("Toast", List.of(
        MealEstimateItem.create("Toast", 4, 100, 48, 4, 9, 260, "database")))));
    sendBoth(JPEG, front).andExpect(jsonPath("$.name").value("Toast"));
    var images = ArgumentCaptor.forClass(MealImages.class);
    Mockito.verify(estimator).estimate(Mockito.eq(USER_ID), images.capture(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
    Assertions.assertEquals(2, images.getValue().images().size());
    var saved = ArgumentCaptor.forClass(MealPhoto.class);
    Mockito.verify(mealPhotoRepository).save(saved.capture());
    Assertions.assertArrayEquals(JPEG, saved.getValue().image());
  }

  @Test
  void moreThanTheMaximumIsTooMany() throws Exception {
    var tooMany = new JSONArray();
    for (var copy = 0; copy <= MealImages.MAXIMUM; copy++) {
      tooMany.put(Base64.getEncoder().encodeToString(JPEG));
    }
    AsyncEndpoint.on(mockMvc).call(post("/nutrition/estimate/")
        .header("Authorization", TestAuthentication.bearer(USER_ID))
        .contentType(MediaType.APPLICATION_JSON)
        .content(new JSONObject().put("images", tooMany).put("language", "de").toString()))
      .andExpect(jsonPath("$.error.code").value(1600));
    Mockito.verifyNoInteractions(estimator);
  }
}
