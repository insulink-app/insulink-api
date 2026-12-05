package de.insulink.api.web.app.user;

import de.insulink.api.user.UserRepository;
import de.insulink.api.user.settings.suggestion.SettingsSuggester;
import de.insulink.api.user.settings.suggestion.SettingsSuggestionInput;
import de.insulink.api.user.settings.suggestion.SettingsSuggestionLimit;
import de.insulink.api.user.settings.suggestion.SettingsSuggestions;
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
import java.util.concurrent.CompletableFuture;

/**
 * An AI review of the user's therapy settings, advisory only
 * ({@code docs/SETTINGS_AI_SUGGESTIONS.md}). Nothing is stored or applied: the
 * app shows the suggestions and the user decides with their diabetes team.
 */
@RestController
public final class SettingsSuggestionController extends AppRestController {
  private static final Logger LOGGER =
    LoggerFactory.getLogger(SettingsSuggestionController.class);

  private final SettingsSuggester suggester;
  private final SettingsSuggestionLimit limit;

  private SettingsSuggestionController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, SettingsSuggester suggester,
    SettingsSuggestionLimit limit
  ) {
    super(authenticationKey, userRepository);
    this.suggester = suggester;
    this.limit = limit;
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
    if (!limit.tryAcquire(findUserId(request), System.currentTimeMillis())) {
      return ApiResponse.error(1702, "daily limit reached").future();
    }
    return suggester.suggest(input.get())
      .thenApply(this::suggestionsResponse)
      .exceptionally(this::suggestionsFailed);
  }

  private ApiResponse suggestionsResponse(SettingsSuggestions suggestions) {
    return ApiResponse.success(suggestions.information());
  }

  /** The app can only say that it failed, so the reason goes to the log. */
  private ApiResponse suggestionsFailed(Throwable failure) {
    LOGGER.error("Settings suggestions failed", failure);
    return ApiResponse.error(1701, "suggestions unavailable");
  }
}
