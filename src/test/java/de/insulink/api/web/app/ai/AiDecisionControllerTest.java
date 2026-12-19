package de.insulink.api.web.app.ai;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.ai.AiOrigin;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * The log is only worth something if a report lands on the right row and on
 * nobody else's, and if the export reads back what was written.
 */
@AppControllerTest(AiDecisionController.class)
final class AiDecisionControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID DECISION_ID = UUID.randomUUID();

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private AiDecisionRepository decisionRepository;

  private AiDecision stored(UUID owner) {
    var decision = AiDecision.of(DECISION_ID, owner, AiDecision.MEAL_ESTIMATE,
      new AiOrigin("claude-opus", "abc123"), new JSONObject().put("carbs", 84));
    Mockito.when(decisionRepository.findById(DECISION_ID))
      .thenReturn(CompletableFuture.completedFuture(Optional.of(decision)));
    Mockito.when(decisionRepository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    return decision;
  }

  private ResultActions report(String outcome) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/ai/decisions/outcome/")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content(new JSONObject().put("id", DECISION_ID.toString())
        .put("outcome", outcome)
        .put("applied", new JSONObject().put("now_percent", 50)).toString()));
  }

  @Test
  void aReportIsWrittenOntoTheUsersOwnJudgement() throws Exception {
    var decision = stored(USER_ID);
    report("automatic").andExpect(jsonPath("$.success").value(true));
    report("changed").andExpect(jsonPath("$.success").value(true));
    Assertions.assertEquals("changed", decision.outcome());
    var reports = (List<?>) decision.information().get("applied");
    Assertions.assertEquals(2, reports.size());
    Assertions.assertEquals("automatic", ((Map<?, ?>) reports.getFirst()).get("outcome"));
    Assertions.assertTrue(decision.applied().contains("now_percent"));
    Assertions.assertNotNull(decision.decidedAt());
  }

  @Test
  void someoneElsesJudgementIsNotFound() throws Exception {
    var decision = stored(UUID.randomUUID());
    report("accepted").andExpect(jsonPath("$.error.code").value(1900));
    Assertions.assertNull(decision.outcome());
  }

  @Test
  void anUnknownOutcomeIsRefused() throws Exception {
    var decision = stored(USER_ID);
    report("whatever").andExpect(jsonPath("$.error.code").value(1901));
    Assertions.assertNull(decision.outcome());
  }

  @Test
  void theLogReadsBackAdviceAndOriginAsObjects() throws Exception {
    var decision = stored(USER_ID);
    Mockito.when(decisionRepository.findByUserIdOrderByAt(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(decision)));
    AsyncEndpoint.on(mockMvc).call(get("/ai/decisions/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(jsonPath("$.decisions[0].kind").value("meal_estimate"))
      .andExpect(jsonPath("$.decisions[0].model").value("claude-opus"))
      .andExpect(jsonPath("$.decisions[0].prompt_version").value("abc123"))
      .andExpect(jsonPath("$.decisions[0].advice.carbs").value(84))
      .andExpect(jsonPath("$.decisions[0].outcome").isEmpty())
      .andExpect(jsonPath("$.decisions[0].applied").isEmpty());
  }
}
