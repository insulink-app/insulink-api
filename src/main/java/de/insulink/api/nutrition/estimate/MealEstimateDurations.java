package de.insulink.api.nutrition.estimate;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * How long the last finished estimates took, kept apart for runs with and
 * without a web search: a product lookup roughly triples a run, so one median
 * over both would be wrong for either. The app turns the expected duration into
 * a progress bar and a "about 8 s left".
 * ponytail: in memory, so a restart falls back to the defaults until
 * {@link #KEPT} runs have finished again; persist them if that matters.
 */
public final class MealEstimateDurations {
  /** How many recent runs each median looks at. */
  private static final int KEPT = 20;
  /** Before any run finished: the doc's 5 to 20 s, and 30 to 60 s with a lookup. */
  private static final long DEFAULT_PLAIN_MILLIS = 15_000;
  private static final long DEFAULT_SEARCHED_MILLIS = 45_000;

  private final Deque<Long> plain = new ArrayDeque<>();
  private final Deque<Long> searched = new ArrayDeque<>();

  public synchronized void record(boolean withSearch, long millis) {
    var durations = withSearch ? searched : plain;
    durations.addLast(millis);
    if (durations.size() > KEPT) {
      durations.removeFirst();
    }
  }

  /** The median of the recent runs of that kind, or its default without any. */
  public synchronized long expectedMillis(boolean withSearch) {
    var durations = withSearch ? searched : plain;
    if (durations.isEmpty()) {
      return withSearch ? DEFAULT_SEARCHED_MILLIS : DEFAULT_PLAIN_MILLIS;
    }
    return durations.stream().sorted().skip(durations.size() / 2).findFirst().orElseThrow();
  }
}
