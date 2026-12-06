package de.insulink.api.web.app.sport;

import de.insulink.api.database.DatabaseRepository;
import de.insulink.api.database.ReplaceQueue;
import de.insulink.api.iterator.AsyncIterator;
import de.insulink.api.web.response.ApiResponse;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * Replaces a user's rows in a per-user sport collection in one shot: delete the
 * existing rows, then insert the fresh set. The app always pushes the complete
 * current list, so replace-all keeps deletes/edits/reorders correct without
 * per-item endpoints. The replaces of one user's collection run one after the
 * other through {@link ReplaceQueue}, or two overlapping pushes stored the
 * collection twice. {@code ponytail:} not transactional across the async
 * steps — a crash mid-replace is repaired by the next push (best-effort sync).
 */
@RequiredArgsConstructor(staticName = "create")
final class SportCollection<T> {
  private final DatabaseRepository<T, UUID> repository;

  CompletableFuture<ApiResponse> replace(
    UUID userId, Supplier<CompletableFuture<List<T>>> existing, List<T> fresh
  ) {
    return ReplaceQueue.SHARED.after(List.of(repository, userId),
      () -> existing.get().thenCompose(rows -> replaceNow(rows, fresh)));
  }

  /**
   * Replaces only the rows from the oldest pushed one on, by {@code startOf},
   * for a log the app caps to its newest entries (workouts, trainings): the
   * older rows it trimmed stay on the account. An empty push deletes nothing.
   */
  CompletableFuture<ApiResponse> replaceSpan(
    UUID userId, Supplier<CompletableFuture<List<T>>> existing, List<T> fresh,
    ToLongFunction<T> startOf
  ) {
    var since = fresh.stream().mapToLong(startOf).min().orElse(Long.MAX_VALUE);
    return replace(userId, () -> existing.get().thenApply(rows -> rows.stream()
      .filter(row -> startOf.applyAsLong(row) >= since).toList()), fresh);
  }

  private CompletableFuture<ApiResponse> replaceNow(List<T> existing, List<T> fresh) {
    return AsyncIterator.execute(existing, repository::delete)
      .thenCompose(_ -> AsyncIterator.execute(fresh, repository::save))
      .thenApply(_ -> ApiResponse.success());
  }
}
