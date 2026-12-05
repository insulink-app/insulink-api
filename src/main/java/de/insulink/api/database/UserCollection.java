package de.insulink.api.database;

import de.insulink.api.iterator.AsyncIterator;
import de.insulink.api.web.response.ApiResponse;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Replaces a user's rows in a per-user collection (meals, drinks, products,
 * health days) in one shot: one bulk delete of the user's rows, then insert the
 * fresh set. The app always pushes the complete current list, so replace-all
 * keeps deletes/edits correct without per-item endpoints.
 *
 * <p>The replaces of one user's collection run one after the other through
 * {@link ReplaceQueue}. The app pushes from two isolates and from a debounce
 * that can fire while the previous push is still on its way, and two such
 * pushes interleaved stored the collection twice; the app then pulled the
 * doubled list back and kept pushing it. {@code ponytail:} still not
 * transactional across the async steps, so a crash mid-replace is repaired by
 * the next push.
 */
@RequiredArgsConstructor(staticName = "create")
public final class UserCollection<T> {
  private static final ReplaceQueue QUEUE = ReplaceQueue.create();

  private final UserOwnedRepository<T, UUID> repository;

  public CompletableFuture<ApiResponse> replace(UUID userId, List<T> fresh) {
    return QUEUE.after(List.of(repository, userId), () -> replaceNow(userId, fresh));
  }

  private CompletableFuture<ApiResponse> replaceNow(UUID userId, List<T> fresh) {
    return repository.deleteAllOfUser(userId)
      .thenCompose(_ -> AsyncIterator.execute(fresh, repository::save))
      .thenApply(_ -> ApiResponse.success());
  }
}
