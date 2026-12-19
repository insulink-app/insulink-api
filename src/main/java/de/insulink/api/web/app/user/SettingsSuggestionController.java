package de.insulink.api.web.app.user;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.user.settings.suggestion.SettingsSuggester;
import de.insulink.api.user.settings.suggestion.SettingsSuggestionInput;
import de.insulink.api.user.settings.suggestion.SettingsSuggestionLimit;
import de.insulink.api.user.settings.suggestion.SettingsSuggestions;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * An AI review of the user's therapy settings, advisory only
 * ({@code docs/SETTINGS_AI_SUGGESTIONS.md}). Nothing is stored or applied: the
 * app shows the suggestions and the user decides with their diabetes team.
 * The review itself is kept in the log of AI judgements
 * ({@code docs/AI_DECISIONS.md}).
 */
@RestController
public final class SettingsSuggestionController extends AppRestController {
  private static final Logger LOGGER =
    LoggerFactory.getLogger(SettingsSuggestionController.class);

  private final SettingsSuggester suggester;
  private final SettingsSuggestionLimit limit;
  private final AiDecisionRepository decisionRepository;

  private SettingsSuggestionController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, SettingsSuggester suggester,
    SettingsSuggestionLimit limit, AiDecisionRepository decisionRepository
  ) {
    super(authenticationKey, userRepository);
    this.suggester = suggester;
    this.limit = limit;
    this.decisionRepository = decisionRepository;
  }

  /**
   * Takes {@code locale}, {@code settings}, {@code stats} and optionally
   * {@code deterministic} ({@link SettingsSuggestionInput}) and answers
   * {@code summary} and {@code suggestions}. 1700 for a body over 256 KB or
   * without {@code settings} and {@code stats}, 1701 when no review came,
   * 1702 once the day's reviews are used up.
   */
  @AppEndpoint
  @RequestMapping(path = {"/settings/ai_suggestions", "/settings/ai_suggestions/"},
    method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> suggestSettings(
    HttpServletRequest request, @RequestBody String payload
  ) {
    var input = SettingsSuggestionInput.parse(payload);
    if (input.isEmpty()) {
      return ApiResponse.error(1700, "invalid request").future();
    }
    var userId = findUserId(request);
    if (!limit.tryAcquire(userId, System.currentTimeMillis())) {
      return ApiResponse.error(1702, "daily limit reached").future();
    }
    return suggester.suggest(input.get())
      .thenCompose(review -> logged(userId, review))
      .exceptionally(this::suggestionsFailed);
  }

  /**
   * Writes the review into the log of AI judgements and answers it with the
   * row's {@code decision_id}, which the app reports adopted rows against. A
   * review that cannot be logged is not answered.
   */
  private CompletableFuture<ApiResponse> logged(UUID userId, SettingsSuggestions review) {
    return decisionRepository.generateAvailableId(UUID::randomUUID)
      .thenCompose(id -> decisionRepository.save(AiDecision.of(id, userId,
        AiDecision.SETTINGS_REVIEW, review.origin(),
        new JSONObject(review.information()))))
      .thenApply(decision -> ApiResponse.success(review.information())
        .expand(Map.of("decision_id", decision.id().toString())));
  }

  /** The app can only say that it failed, so the reason goes to the log. */
  private ApiResponse suggestionsFailed(Throwable failure) {
    LOGGER.error("Settings suggestions failed", failure);
    return ApiResponse.error(1701, "suggestions unavailable");
  }
}
