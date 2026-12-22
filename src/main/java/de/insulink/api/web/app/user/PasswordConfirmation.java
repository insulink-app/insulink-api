package de.insulink.api.web.app.user;

import de.insulink.api.hashing.Hashing;
import de.insulink.api.user.User;
import de.insulink.api.web.app.authentication.SignInThrottle;
import de.insulink.api.web.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Asks for the account password again inside a session, before a change a
 * stolen session must not be able to make (new password, new data key,
 * deletion). The attempts go through {@link SignInThrottle} and so share the
 * sign-in limit: without it a session could try passwords without end.
 */
@Component
@RequiredArgsConstructor
public final class PasswordConfirmation {
  private final Hashing hashing;
  private final SignInThrottle throttle;

  /**
   * Nothing when {@code password} is the user's, else the answer to send:
   * 1003 while the throttle refuses attempts, 1000 for a wrong password or a
   * user that no longer exists.
   */
  public Optional<ApiResponse> refusal(User user, String password, String address) {
    if (user == null) {
      return Optional.of(ApiResponse.error(1000));
    }
    if (!throttle.attempt(user, address)) {
      return Optional.of(ApiResponse.error(1003));
    }
    if (!hashing.matches(password, user.password())) {
      return Optional.of(ApiResponse.error(1000));
    }
    throttle.succeeded(user, address);
    return Optional.empty();
  }
}
