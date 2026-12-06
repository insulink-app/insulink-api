package de.insulink.api.database;

import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Runs the replace-all syncs that share a key strictly one after the other.
 * Two overlapping replaces of the same collection used to interleave: the
 * second one's bulk delete ran before the first one's rows had landed, so both
 * sets stayed and the user's collection was stored twice. In-process only,
 * which holds for the single API instance the compose file runs.
 */
@NoArgsConstructor(staticName = "create")
public final class ReplaceQueue {
  /** The one queue every replace-all sync of this process goes through. */
  public static final ReplaceQueue SHARED = create();

  private final Map<Object, CompletableFuture<?>> tails = new ConcurrentHashMap<>();

  /**
   * Starts {@code replace} once the replace queued before it under {@code key}
   * has finished, whether that one succeeded or not, and hands back its
   * outcome. The key is dropped again once nothing is queued behind it.
   */
  public synchronized <R> CompletableFuture<R> after(
    Object key, Supplier<CompletableFuture<R>> replace
  ) {
    var previous = tails.getOrDefault(key, CompletableFuture.completedFuture(null));
    var current = previous.handle((_, _) -> key).thenCompose(_ -> replace.get());
    tails.put(key, current);
    current.whenComplete((_, _) -> tails.remove(key, current));
    return current;
  }
}
