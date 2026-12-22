package de.insulink.api.web.app.insulin;

import de.insulink.api.iterator.AsyncIterator;
import lombok.RequiredArgsConstructor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/**
 * Stores an append-only push keyed by time: every pushed row whose time the
 * user has no row at yet is inserted, every other one is skipped, and nothing
 * is ever updated or deleted. A repeated push therefore writes nothing, which is
 * what lets the app resend a batch whose answer it never saw.
 *
 * <p>Only the pushed times are looked up, never the user's whole history, so a
 * push costs the same after a year of rows as after a day.
 */
@RequiredArgsConstructor(staticName = "create")
final class UnseenRows<T> {
  private final Function<List<Long>, CompletableFuture<List<T>>> findAtTimes;
  private final ToLongFunction<T> timeOf;
  private final Function<T, CompletableFuture<T>> save;

  /** Inserts the unseen rows and answers how many that were. */
  CompletableFuture<Integer> insert(List<T> pushed) {
    var pushedByTime = distinctByTime(pushed);
    if (pushedByTime.isEmpty()) {
      return CompletableFuture.completedFuture(0);
    }
    return findAtTimes.apply(List.copyOf(pushedByTime.keySet()))
      .thenApply(existing -> unseen(pushedByTime, existing))
      .thenCompose(this::saveAll);
  }

  /** The pushed rows by time, the first one kept when a push repeats a time. */
  private Map<Long, T> distinctByTime(List<T> pushed) {
    return pushed.stream().collect(Collectors.toMap(
      timeOf::applyAsLong, Function.identity(), (kept, _) -> kept, LinkedHashMap::new));
  }

  private List<T> unseen(Map<Long, T> pushedByTime, List<T> existing) {
    var storedTimes = existing.stream().map(timeOf::applyAsLong).collect(Collectors.toSet());
    return pushedByTime.entrySet().stream()
      .filter(entry -> !storedTimes.contains(entry.getKey()))
      .map(Map.Entry::getValue)
      .toList();
  }

  private CompletableFuture<Integer> saveAll(List<T> unseen) {
    return AsyncIterator.execute(unseen, save).thenApply(List::size);
  }
}
