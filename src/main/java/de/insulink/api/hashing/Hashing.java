package de.insulink.api.hashing;

import de.mkammerer.argon2.Argon2;
import de.mkammerer.argon2.Argon2Factory;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Password hashes. New ones are Argon2id, the variant recommended for
 * passwords. The hashes written before the switch are Argon2i and keep
 * verifying: the library checks a hash only against the variant it is asked
 * for, so the variant is read off the stored hash and the matching one used.
 */
@Component
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Hashing {
  private static final String LEGACY_PREFIX = "$argon2i$";

  private final Argon2 argon2 =
    Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id);
  private final Argon2 legacyArgon2 =
    Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2i);

  public String hash(String input) {
    var password = input.toCharArray();
    try {
      return argon2.hash(3, 65536, 1, password);
    } finally {
      argon2.wipeArray(password);
    }
  }

  public boolean matches(String input, String hash) {
    var password = input.toCharArray();
    var verifier = hash.startsWith(LEGACY_PREFIX) ? legacyArgon2 : argon2;
    try {
      return verifier.verify(hash, password);
    } finally {
      verifier.wipeArray(password);
    }
  }
}
