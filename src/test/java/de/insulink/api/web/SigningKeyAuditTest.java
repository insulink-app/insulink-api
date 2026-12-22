package de.insulink.api.web;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** What the startup check of the token signing keys reports, and what not. */
final class SigningKeyAuditTest {
  private static final String STRONG = "a".repeat(SigningKeyAudit.MINIMUM_BYTES);
  private static final String OTHER_STRONG = "b".repeat(SigningKeyAudit.MINIMUM_BYTES);

  @Test
  void twoDifferentKeysOfFullLengthAreFine() {
    Assertions.assertTrue(
      SigningKeyAudit.create(STRONG, OTHER_STRONG).problems().isEmpty());
  }

  @Test
  void aShortKeyIsReportedByItsSettingAndNeverByItsValue() {
    var problems = SigningKeyAudit.create("short-secret", OTHER_STRONG).problems();
    Assertions.assertEquals(1, problems.size());
    Assertions.assertTrue(problems.getFirst().contains("web.authentication_key"));
    Assertions.assertFalse(problems.getFirst().contains("short-secret"));
  }

  @Test
  void oneKeyForBothJobsIsReported() {
    var problems = SigningKeyAudit.create(STRONG, STRONG).problems();
    Assertions.assertEquals(1, problems.size());
    Assertions.assertTrue(problems.getFirst().contains("same key"));
  }

  /** The check must never be the reason the api does not start. */
  @Test
  void missingKeysAreReportedWithoutThrowing() {
    var audit = SigningKeyAudit.create(null, null);
    Assertions.assertEquals(2, audit.problems().size());
    Assertions.assertDoesNotThrow(audit::logProblems);
  }
}
