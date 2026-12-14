package de.insulink.api.web.app.chat;

import de.insulink.api.chat.DataChatInput;
import de.insulink.api.chat.DataChatLimit;
import de.insulink.api.chat.DataChatter;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * An AI answer to a question about the user's own data, informational only
 * ({@code docs/AI_DATA_CHAT.md}). Nothing is stored: the app keeps the
 * conversation and sends it again with every question.
 */
@RestController
public final class DataChatController extends AppRestController {
  private static final Logger LOGGER = LoggerFactory.getLogger(DataChatController.class);

  private final DataChatter chatter;
  private final DataChatLimit limit;

  private DataChatController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, DataChatter chatter, DataChatLimit limit
  ) {
    super(authenticationKey, userRepository);
    this.chatter = chatter;
    this.limit = limit;
  }

  /**
   * Takes {@code locale}, {@code messages} and {@code data}
   * ({@link DataChatInput}) and answers {@code answer}. 1800 for a body over
   * 512 KB or not well formed, 1801 when no answer came, 1802 once the day's
   * answers are used up.
   */
  @AppEndpoint
  @RequestMapping(path = {"/ai/chat", "/ai/chat/"}, method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> chat(
    HttpServletRequest request, @RequestBody String payload
  ) {
    var input = DataChatInput.parse(payload);
    if (input.isEmpty()) {
      return ApiResponse.error(1800, "invalid request").future();
    }
    if (!limit.tryAcquire(findUserId(request), System.currentTimeMillis())) {
      return ApiResponse.error(1802, "daily limit reached").future();
    }
    return chatter.answer(input.get())
      .thenApply(answer -> ApiResponse.success(Map.<String, Object>of("answer", answer)))
      .exceptionally(this::chatFailed);
  }

  /** The app can only say that it failed, so the reason goes to the log. */
  private ApiResponse chatFailed(Throwable failure) {
    LOGGER.error("Data chat failed", failure);
    return ApiResponse.error(1801, "answer unavailable");
  }
}
