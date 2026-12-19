package de.insulink.api.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Which model and which wording produced an AI judgement, so a wrong one can
 * later be told apart from the version that gave it. {@code promptVersion} is
 * a hash of the fixed prompt texts: it changes by itself whenever they do, and
 * nobody has to remember to count a number up.
 */
public record AiOrigin(String model, String promptVersion) {
  private static final int VERSION_LENGTH = 12;

  /** The origin for a prompt asked of {@code model}, hashed over its fixed texts. */
  public static AiOrigin ofPrompt(String model, String... fixedTexts) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      for (var text : fixedTexts) {
        digest.update(text.getBytes(StandardCharsets.UTF_8));
      }
      return new AiOrigin(model,
        HexFormat.of().formatHex(digest.digest()).substring(0, VERSION_LENGTH));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  /**
   * With the model the run names as the one that answered, which differs from
   * the one asked for when the fallback stepped in.
   */
  public AiOrigin answeredBy(Optional<String> answering) {
    return answering.map(name -> new AiOrigin(name, promptVersion)).orElse(this);
  }
}
