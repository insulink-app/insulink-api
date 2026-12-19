package de.insulink.api.web.app.ai;

import de.insulink.api.ai.AiDecision;
import de.insulink.api.ai.AiDecisionRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The user's log of AI judgements ({@code docs/AI_DECISIONS.md}): read for the
 * account export, and told by the app what became of each one. The rows
 * themselves are written by the endpoints that ask a model.
 */
@RestController
public final class AiDecisionController extends AppRestController {
  private final AiDecisionRepository decisionRepository;

  private AiDecisionController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, AiDecisionRepository decisionRepository
  ) {
    super(authenticationKey, userRepository);
    this.decisionRepository = decisionRepository;
  }

  /**
   * Every judgement, oldest first.
   * ponytail: the whole log in one answer, a time window once it grows large.
   */
  @AppEndpoint
  @RequestMapping(path = "/ai/decisions/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findDecisions(HttpServletRequest request) {
    return decisionRepository.findByUserIdOrderByAt(findUserId(request))
      .thenApply(decisions -> decisions.stream().map(AiDecision::information).toList())
      .thenApply(decisions -> ApiResponse.success(Map.of("decisions", decisions)));
  }

  /**
   * Takes {@code id}, {@code outcome} (automatic, accepted, changed or
   * discarded) and optionally {@code applied}, the values actually used.
   * 1900 when there is no such judgement or it is someone else's, 1901 for an
   * unknown outcome or once the judgement's reports are full. Each call adds
   * a report; none replaces an earlier one.
   */
  @AppEndpoint
  @RequestMapping(path = "/ai/decisions/outcome/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> reportOutcome(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var decisionId = body.getUUID("id");
    if (decisionId == null) {
      return ApiResponse.error(1900, "decision not found").future();
    }
    var userId = findUserId(request);
    return decisionRepository.findById(decisionId)
      .thenCompose(decision -> decide(decision, userId, body));
  }

  private CompletableFuture<ApiResponse> decide(
    Optional<AiDecision> decision, UUID userId, ApiRequestBody body
  ) {
    var owned = decision.filter(found -> found.userId().equals(userId));
    if (owned.isEmpty()) {
      return ApiResponse.error(1900, "decision not found").future();
    }
    var outcome = body.getString("outcome", 32);
    var applied = Optional.ofNullable(body.raw().optJSONObject("applied"))
      .orElseGet(JSONObject::new);
    if (!owned.get().takes(outcome, applied)) {
      return ApiResponse.error(1901, "invalid outcome").future();
    }
    return decisionRepository.save(owned.get().decide(outcome, applied))
      .thenApply(_ -> ApiResponse.success());
  }
}
