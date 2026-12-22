package de.insulink.api.web.app.authentication;

import com.maxmind.geoip2.DatabaseReader;
import de.insulink.api.user.User;
import de.insulink.api.user.UserRepository;
import de.insulink.api.user.session.UserSession;
import de.insulink.api.user.session.UserSessionRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@RestController
public final class SessionController extends AuthenticationController {
  private SessionController(
    @Qualifier("authenticationKey") Key authenticationKey,
    @Qualifier("refreshKey") Key refreshKey,
    UserRepository userRepository, UserSessionRepository sessionRepository,
    DatabaseReader geoDatabaseReader
  ) {
    super(authenticationKey, refreshKey, userRepository, sessionRepository,
      geoDatabaseReader);
  }

  @RequestMapping(path = "/refresh/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> refresh(
    @RequestBody String payload, HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var refreshToken = body.getString("refresh_token");
    var result = verifyToken(refreshKey(), refreshToken);
    if (result == null) {
      return ApiResponse.error(1000).future();
    }
    var userId = UUID.fromString(result.get("id", String.class));
    var sessionId = UUID.fromString(result.get("session", String.class));
    return userRepository().existsById(userId)
      .thenCompose(userExists -> sessionRepository().existsById(sessionId)
        .thenCompose(sessionExists -> refresh(refreshToken,
          result.getIssuedAt(), userId, sessionId, userExists,
          sessionExists)));
  }

  private CompletableFuture<ApiResponse> refresh(
    String refreshToken, Date issuedAt, UUID userId, UUID sessionId,
    boolean userExists, boolean sessionExists
  ) {
    if (!userExists || !sessionExists) {
      return ApiResponse.error(1001).future();
    }
    return userRepository().findById(userId)
      .thenCompose(user -> sessionRepository().findById(sessionId)
        .thenApply(session -> refresh(refreshToken, issuedAt,
          user.get(), session.get())));
  }

  /**
   * A properly signed token the session no longer accepts is an older copy
   * coming back: either a stolen one or one the owner already traded in. Both
   * mean the session can no longer be trusted, so it is closed. What counts as
   * older is {@link UserSession#acceptsRefreshToken}'s call.
   */
  private ApiResponse refresh(
    String refreshToken, Date issuedAt, User user, UserSession session
  ) {
    if (!session.acceptsRefreshToken(refreshToken, issuedAt)) {
      closeSession(session);
      return ApiResponse.error(1002);
    }
    session.markRedeemed(issuedAt);
    var authenticationToken = generateAuthenticationToken(user.id(), session.id());
    return ApiResponse.success(Map.of(
      "authentication_token", authenticationToken,
      "refresh_token", rotateRefreshToken(user, session)));
  }

  /**
   * Hands out a new refresh token for both the current and the replaced one.
   * Only a digest is stored, so the current token cannot be handed back again;
   * a retried or doubled refresh (the app and its background service at once)
   * still works, because the token the other caller holds becomes the replaced
   * one and stays good for one more rotation.
   */
  private String rotateRefreshToken(User user, UserSession session) {
    var newRefreshToken = generateRefreshToken(user.id(), session.id());
    session.updateRefreshToken(newRefreshToken);
    sessionRepository().save(session);
    return newRefreshToken;
  }

  /**
   * Closes the session the token names. Guarded like every other session
   * endpoint, so the filter has checked the token before it is read here: an
   * expired one answers 417 and the client refreshes and retries, instead of
   * the logout failing and the session staying open.
   */
  @AppEndpoint
  @RequestMapping(path = "/logout/", method = RequestMethod.GET)
  public CompletableFuture<Void> logout(
    HttpServletRequest request
  ) {
    var sessionId = findSessionId(request);
    return sessionRepository().findById(sessionId)
      .thenCompose(session -> session.map(this::closeSession)
        .orElseGet(() -> CompletableFuture.completedFuture(null)));
  }

  private CompletableFuture<Void> closeSession(UserSession session) {
    session.close();
    return sessionRepository().save(session).thenApply(_ -> null);
  }

  @AppEndpoint
  @RequestMapping(path = "/authorized/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> isAuthorized(
    HttpServletRequest request
  ) {
    return findUser(request)
      .exceptionally(_ -> null)
      .thenApply(user -> ApiResponse.success(Map.of("authorized", user != null)));
  }
}