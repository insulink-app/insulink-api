package de.insulink.api.user.settings.suggestion;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

/** A few reviews per user and rolling day; another user is not affected. */
final class SettingsSuggestionLimitTest {
  private final SettingsSuggestionLimit limit = new SettingsSuggestionLimit();
  private final UUID userId = UUID.randomUUID();

  private void useUpTheDay(long now) {
    for (var call = 0; call < SettingsSuggestionLimit.MAXIMUM_PER_DAY; call++) {
      Assertions.assertTrue(limit.tryAcquire(userId, now));
    }
  }

  @Test
  void theCallAfterTheDailyMaximumIsRefused() {
    useUpTheDay(1_000L);
    Assertions.assertFalse(limit.tryAcquire(userId, 2_000L));
    Assertions.assertTrue(limit.tryAcquire(UUID.randomUUID(), 2_000L));
  }

  @Test
  void callsOlderThanADayNoLongerCount() {
    useUpTheDay(1_000L);
    Assertions.assertTrue(limit.tryAcquire(userId, 1_000L + Duration.ofDays(1).toMillis()));
  }
}
