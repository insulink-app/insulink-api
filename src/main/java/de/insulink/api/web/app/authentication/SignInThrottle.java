package de.insulink.api.web.app.authentication;

import de.insulink.api.user.User;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts password attempts per account and per client address and refuses
 * further ones once either has failed too often within the window, so a
 * password cannot be guessed by trying. An address gets more attempts than an
 * account, because many phones can share one carrier address.
 *
 * An attempt is counted before its password is verified and taken back when
 * it turns out right. Counting only afterwards let attempts sent at the same
 * time all pass the check before any of them had failed.
 *
 * A sign-in is counted on the account name. A password confirmed inside a
 * session ({@link #attempt(User, String)}) is counted on that name too, so
 * both share one limit, and on the account id, which a rename does not reset.
 *
 * ponytail: in memory, so it resets with a restart and only covers one api
 * instance; move it to the database if the api ever runs more than once.
 */
@Component
public final class SignInThrottle {
  private static final int MAXIMUM_ACCOUNT_FAILURES = 5;
  private static final int MAXIMUM_ADDRESS_FAILURES = 20;
  private static final long WINDOW_MS = 15 * 60 * 1000L;
  private static final int MAXIMUM_TRACKED = 10_000;

  private final ConcurrentHashMap<String, Failures> failures =
    new ConcurrentHashMap<>();

  /** Counts a sign-in attempt for {@code name}, or refuses it. */
  public boolean attempt(String name, String address) {
    return attempt(List.of(accountKey(name)), addressKey(address));
  }

  /** Counts a password confirmation by a signed-in {@code user}, or refuses it. */
  public boolean attempt(User user, String address) {
    return attempt(accountKeys(user), addressKey(address));
  }

  /** The password was right: forgets the name's failures and this attempt. */
  public void succeeded(String name, String address) {
    succeeded(List.of(accountKey(name)), addressKey(address));
  }

  public void succeeded(User user, String address) {
    succeeded(accountKeys(user), addressKey(address));
  }

  private synchronized boolean attempt(List<String> accountKeys, String addressKey) {
    var blocked = count(addressKey) >= MAXIMUM_ADDRESS_FAILURES
      || accountKeys.stream().anyMatch(key -> count(key) >= MAXIMUM_ACCOUNT_FAILURES);
    if (blocked) {
      return false;
    }
    forgetExpiredWhenFull();
    accountKeys.forEach(this::increment);
    increment(addressKey);
    return true;
  }

  /**
   * The address only gives back the one attempt: other accounts behind it may
   * be failing still.
   */
  private synchronized void succeeded(List<String> accountKeys, String addressKey) {
    accountKeys.forEach(failures::remove);
    failures.computeIfPresent(addressKey, (_, counted) -> counted.oneFewer());
  }

  private int count(String key) {
    var entry = failures.get(key);
    return entry == null || entry.isExpired() ? 0 : entry.count();
  }

  private void increment(String key) {
    failures.merge(key, Failures.first(), Failures::next);
  }

  /** Keeps a flood of made-up names from growing the map without bound. */
  private void forgetExpiredWhenFull() {
    if (failures.size() < MAXIMUM_TRACKED) {
      return;
    }
    failures.values().removeIf(Failures::isExpired);
  }

  private String accountKey(String name) {
    return "name:" + String.valueOf(name).strip().toLowerCase();
  }

  private List<String> accountKeys(User user) {
    return List.of(accountKey(user.name()), "user:" + user.id());
  }

  private String addressKey(String address) {
    return "address:" + address;
  }

  private record Failures(int count, long firstAt) {
    static Failures first() {
      return new Failures(1, System.currentTimeMillis());
    }

    Failures next(Failures ignored) {
      return isExpired() ? first() : new Failures(count + 1, firstAt);
    }

    /** Null, which removes the entry, once nothing is left to count. */
    Failures oneFewer() {
      return count <= 1 ? null : new Failures(count - 1, firstAt);
    }

    boolean isExpired() {
      return System.currentTimeMillis() - firstAt > WINDOW_MS;
    }
  }
}
