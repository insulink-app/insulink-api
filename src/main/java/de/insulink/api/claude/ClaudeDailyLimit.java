package de.insulink.api.claude;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Model runs per user in the last 24 hours. Each one runs the model on the
 * server's subscription, so every feature that asks it caps its own calls.
 * ponytail: in memory, starts over with the api; one api instance.
 */
public class ClaudeDailyLimit {
  private static final long DAY_MILLIS = Duration.ofDays(1).toMillis();

  private final int maximumPerDay;
  private final Map<UUID, Deque<Long>> calls = new HashMap<>();

  protected ClaudeDailyLimit(int maximumPerDay) {
    this.maximumPerDay = maximumPerDay;
  }

  /** Counts a call at {@code now} (epoch ms), or refuses it once the day is used up. */
  public synchronized boolean tryAcquire(UUID userId, long now) {
    var userCalls = calls.computeIfAbsent(userId, _ -> new ArrayDeque<>());
    while (!userCalls.isEmpty() && userCalls.peekFirst() <= now - DAY_MILLIS) {
      userCalls.pollFirst();
    }
    if (userCalls.size() >= maximumPerDay) {
      return false;
    }
    userCalls.addLast(now);
    return true;
  }
}
