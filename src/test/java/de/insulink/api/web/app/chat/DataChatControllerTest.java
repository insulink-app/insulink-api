package de.insulink.api.web.app.chat;

import de.insulink.api.chat.DataChatLimit;
import de.insulink.api.chat.DataChatter;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The answer comes from the model; this endpoint owns the edge: a well formed
 * body, the daily limit, and a failed run reported as unavailable.
 */
@AppControllerTest(DataChatController.class)
final class DataChatControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private DataChatter chatter;
  @MockitoBean
  private DataChatLimit limit;

  @BeforeEach
  void allowTheCall() {
    Mockito.when(limit.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong())).thenReturn(true);
  }

  private ResultActions send(String body) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/ai/chat")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content(body));
  }

  private static String validBody() {
    var question = new JSONObject().put("role", "user").put("text", "How were my nights?");
    return new JSONObject().put("locale", "en").put("messages", new JSONArray().put(question))
      .put("data", new JSONObject()).toString();
  }

  @Test
  void theAnswerIsReturned() throws Exception {
    Mockito.when(chatter.answer(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture("Stable."));
    send(validBody())
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.answer").value("Stable."));
  }

  @Test
  void aBodyWithoutMessagesIsRefusedWithoutAskingTheModel() throws Exception {
    send(new JSONObject().put("data", new JSONObject()).toString())
      .andExpect(jsonPath("$.error.code").value(1800));
    Mockito.verifyNoInteractions(chatter);
  }

  @Test
  void theDailyLimitRefusesWithoutAskingTheModel() throws Exception {
    Mockito.when(limit.tryAcquire(Mockito.eq(USER_ID), Mockito.anyLong())).thenReturn(false);
    send(validBody()).andExpect(jsonPath("$.error.code").value(1802));
    Mockito.verifyNoInteractions(chatter);
  }

  @Test
  void aRunWithoutAnswerBecomesUnavailable() throws Exception {
    Mockito.when(chatter.answer(Mockito.any()))
      .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
    send(validBody()).andExpect(jsonPath("$.error.code").value(1801));
  }
}
