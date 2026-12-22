package de.insulink.api.web.app.user;

import de.insulink.api.user.User;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@RestController
public final class UserNameController extends AppRestController {
  private UserNameController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository
  ) {
    super(authenticationKey, userRepository);
  }

  /**
   * 1000 for a blank name or one above {@link User#MAXIMUM_NAME_LENGTH}, 1007
   * for a name another account already has.
   */
  @AppEndpoint
  @RequestMapping(path = "/user/name/change/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> changeUserName(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var name = body.getSanitizedString("name");
    if (name.isBlank() || name.length() > User.MAXIMUM_NAME_LENGTH) {
      return ApiResponse.error(1000).future();
    }
    return findUser(request).thenCompose(user -> userRepository()
      .findByName(name).thenCompose(holder -> changeUserName(user, name, holder)));
  }

  /**
   * {@code holder} is the account that has the name now, if any. Renaming to
   * the name the caller already has is fine.
   */
  private CompletableFuture<ApiResponse> changeUserName(
    User user, String name, Optional<User> holder
  ) {
    if (user == null) {
      return ApiResponse.error(1000).future();
    }
    if (holder.filter(other -> !other.id().equals(user.id())).isPresent()) {
      return ApiResponse.error(1007).future();
    }
    user.changeName(name);
    return userRepository().save(user).thenApply(_ -> ApiResponse.success())
      .exceptionally(this::renameFailed);
  }

  /**
   * Two renames to one name at the same time both pass the lookup; the unique
   * column then refuses the second save, which is answered like a taken name.
   * Any other failure stays a failure.
   */
  private ApiResponse renameFailed(Throwable failure) {
    var cause = failure instanceof CompletionException ? failure.getCause() : failure;
    if (cause instanceof DataIntegrityViolationException) {
      return ApiResponse.error(1007);
    }
    throw new CompletionException(cause);
  }
}
