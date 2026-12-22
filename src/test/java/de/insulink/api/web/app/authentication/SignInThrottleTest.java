package de.insulink.api.web.app.authentication;

import de.insulink.api.user.User;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The limit on password attempts. An attempt counts from the moment it is
 * made, not from when its password turned out wrong: otherwise requests sent
 * together all pass before the first of them has failed.
 */
final class SignInThrottleTest {
  private static final String ADDRESS = "203.0.113.7";

  private final SignInThrottle throttle = new SignInThrottle();

  private long allowed(int attempts, String name) {
    return IntStream.range(0, attempts)
      .filter(_ -> throttle.attempt(name, ADDRESS)).count();
  }

  @Test
  void attemptsStillBeingVerifiedCountAgainstTheLimit() {
    Assertions.assertEquals(5, allowed(50, "lukas"));
  }

  @Test
  void theNameIsCountedWhateverItsSpelling() {
    Assertions.assertEquals(5, allowed(5, "Lukas"));
    Assertions.assertFalse(throttle.attempt(" lukas ", ADDRESS));
  }

  @Test
  void aRightPasswordForgetsTheAccountsEarlierAttempts() {
    allowed(4, "lukas");
    Assertions.assertTrue(throttle.attempt("lukas", ADDRESS));
    throttle.succeeded("lukas", ADDRESS);
    Assertions.assertEquals(5, allowed(50, "lukas"));
  }

  /** Many phones share one carrier address; their sign-ins must not add up. */
  @Test
  void successfulSignInsDoNotUseUpTheAddress() {
    for (var signIn = 0; signIn < 100; signIn++) {
      Assertions.assertTrue(throttle.attempt("user" + signIn, ADDRESS));
      throttle.succeeded("user" + signIn, ADDRESS);
    }
  }

  @Test
  void anAddressFailingForManyAccountsIsRefused() {
    for (var account = 0; account < 20; account++) {
      Assertions.assertTrue(throttle.attempt("user" + account, ADDRESS));
    }
    Assertions.assertFalse(throttle.attempt("someone else", ADDRESS));
    Assertions.assertTrue(throttle.attempt("someone else", "198.51.100.9"));
  }

  @Test
  void aConfirmationInsideASessionSharesTheSignInLimit() {
    var user = User.create(UUID.randomUUID(), "Lukas", "hash", "de", true, 0L);
    allowed(3, "lukas");
    Assertions.assertTrue(throttle.attempt(user, ADDRESS));
    Assertions.assertTrue(throttle.attempt(user, ADDRESS));
    Assertions.assertFalse(throttle.attempt(user, ADDRESS));
    Assertions.assertFalse(throttle.attempt("lukas", ADDRESS));
  }

  /** The account id keeps counting when the session renames the account. */
  @Test
  void renamingTheAccountDoesNotResetItsConfirmationAttempts() {
    var id = UUID.randomUUID();
    var before = User.create(id, "Lukas", "hash", "de", true, 0L);
    var renamed = User.create(id, "Somebody", "hash", "de", true, 0L);
    for (var attempt = 0; attempt < 5; attempt++) {
      Assertions.assertTrue(throttle.attempt(before, ADDRESS));
    }
    Assertions.assertFalse(throttle.attempt(renamed, ADDRESS));
  }
}
