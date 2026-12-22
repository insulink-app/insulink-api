package de.insulink.api.web;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Looks at the two token signing keys from {@code config.ini} once at startup.
 * A key below {@link #MINIMUM_BYTES} is weaker than the HS256 signature it
 * makes, and one key used for both jobs lets an access token pass as a refresh
 * token. It only logs: a start that failed here would take a running
 * deployment down over a setting that has worked so far.
 */
@RequiredArgsConstructor(staticName = "create")
public final class SigningKeyAudit {
  private static final Logger LOGGER = LoggerFactory.getLogger(SigningKeyAudit.class);
  static final int MINIMUM_BYTES = 32;

  private final String authenticationKey;
  private final String refreshKey;

  /** What is wrong with the keys, one line each; nothing when they are fine. */
  public List<String> problems() {
    var problems = new ArrayList<String>();
    if (isShort(authenticationKey)) {
      problems.add("web.authentication_key is shorter than " + MINIMUM_BYTES + " bytes");
    }
    if (isShort(refreshKey)) {
      problems.add("web.refresh_key is shorter than " + MINIMUM_BYTES + " bytes");
    }
    if (authenticationKey != null && authenticationKey.equals(refreshKey)) {
      problems.add("web.authentication_key and web.refresh_key are the same key");
    }
    return problems;
  }

  public void logProblems() {
    problems().forEach(problem ->
      LOGGER.error("Insecure token signing key in config.ini: {}", problem));
  }

  private boolean isShort(String key) {
    return key == null
      || key.getBytes(StandardCharsets.UTF_8).length < MINIMUM_BYTES;
  }
}
