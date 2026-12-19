package de.insulink.api.web.app.user;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.user.settings.suggestion.SettingsSuggester;
import de.insulink.api.user.settings.suggestion.SettingsSuggestionLimit;
import de.insulink.api.user.settings.suggestion.SettingsSuggestions;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Assertions;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The review comes from the model; this endpoint owns the edge: a bounded body,
 * the daily limit, and the contract's shape with nulls kept as nulls.
 */
@AppControllerTest(SettingsSuggestionController.class)
final class SettingsSuggestionControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID DECISION_ID = UUID.randomUUID();

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private SettingsSuggester suggester;
  @MockitoBean
  private SettingsSuggestionLimit limit;
  @MockitoBean
  private AiDecisionRepository decisionRepository;

  @BeforeEach
  void allowTheCall() {
    Mockito.when(limit.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong())).thenReturn(true);
    Mockito.when(decisionRepository.generateAvailableId(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(DECISION_ID));
    Mockito.when(decisionRepository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
  }

  private ResultActions send(String body) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/settings/ai_suggestions")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content(body));
  }

  private static String validBody() {
    return new JSONObject().put("locale", "en").put("settings", new JSONObject())
      .put("stats", new JSONObject()).toString();
  }

  @Test
  void theValidatedReviewIsReturnedWithNullsKept() throws Exception {
    var review = SettingsSuggestions.fromJson(new JSONObject().put("summary", "Fine.")
      .put("suggestions", new JSONArray().put(new JSONObject().put("setting", "other")
        .put("block", JSONObject.NULL).put("current", JSONObject.NULL)
        .put("proposed", JSONObject.NULL).put("reason", "More data needed."))));
    Mockito.when(suggester.suggest(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(review));
    send(validBody())
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.summary").value("Fine."))
      .andExpect(jsonPath("$.decision_id").value(DECISION_ID.toString()))
      .andExpect(jsonPath("$.suggestions[0].setting").value("other"))
      .andExpect(jsonPath("$.suggestions[0].block").isEmpty())
      .andExpect(jsonPath("$.suggestions[0].proposed").hasJsonPath());
    var logged = ArgumentCaptor.forClass(AiDecision.class);
    Mockito.verify(decisionRepository).save(logged.capture());
    Assertions.assertEquals("settings_review", logged.getValue().kind());
    Assertions.assertEquals(USER_ID, logged.getValue().userId());
  }

  @Test
  void aBodyWithoutStatsIsRefusedWithoutAskingTheModel() throws Exception {
    send(new JSONObject().put("settings", new JSONObject()).toString())
      .andExpect(jsonPath("$.error.code").value(1700));
    Mockito.verifyNoInteractions(suggester);
  }

  @Test
  void theDailyLimitRefusesWithoutAskingTheModel() throws Exception {
    Mockito.when(limit.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong())).thenReturn(false);
    send(validBody()).andExpect(jsonPath("$.error.code").value(1702));
    Mockito.verifyNoInteractions(suggester);
  }

  @Test
  void aRunWithoutAnswerBecomesUnavailable() throws Exception {
    Mockito.when(suggester.suggest(Mockito.any()))
      .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
    send(validBody()).andExpect(jsonPath("$.error.code").value(1701));
  }
}
