package de.insulink.api.user.settings.suggestion;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Settings reviews per user in the last 24 hours. Each one runs the model on
 * the server's subscription, and the user's data hardly changes within a day.
 * ponytail: in memory, starts over with the api; one api instance.
 */
public final class SettingsSuggestionLimit {
  public static final int MAXIMUM_PER_DAY = 5;
  private static final long DAY_MILLIS = Duration.ofDays(1).toMillis();

  private final Map<UUID, Deque<Long>> calls = new HashMap<>();

  /** Counts a call at {@code now} (epoch ms), or refuses it once the day is used up. */
  public synchronized boolean tryAcquire(UUID userId, long now) {
    var userCalls = calls.computeIfAbsent(userId, _ -> new ArrayDeque<>());
    while (!userCalls.isEmpty() && userCalls.peekFirst() <= now - DAY_MILLIS) {
      userCalls.pollFirst();
    }
    if (userCalls.size() >= MAXIMUM_PER_DAY) {
      return false;
    }
    userCalls.addLast(now);
    return true;
  }
}
