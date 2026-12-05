package de.insulink.api.database;

import de.insulink.api.nutrition.Meal;
import de.insulink.api.nutrition.MealRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;

/**
 * Two replace-all pushes of the same user that overlap. The app sends them from
 * two isolates and from a debounce that fires while the previous push is still
 * on its way, so this is the normal case, not a corner one. The repository
 * holds every insert until the test opens the database: the window in which the
 * second push's delete used to run before the first push's rows had landed,
 * so both pushes' rows stayed.
 */
final class UserCollectionTest {
  private static final UUID USER_ID = UUID.randomUUID();

  private final List<Meal> rows = new CopyOnWriteArrayList<>();
  private final CompletableFuture<Void> databaseOpen = new CompletableFuture<>();
  private final MealRepository repository = Mockito.mock(MealRepository.class);

  @BeforeEach
  void stubRepository() {
    Mockito.when(repository.deleteAllOfUser(USER_ID))
      .thenAnswer(_ -> CompletableFuture.completedFuture(deleteRows()));
    Mockito.when(repository.save(Mockito.any()))
      .thenAnswer(invocation -> databaseOpen
        .thenApply(_ -> insertRow(invocation.getArgument(0))));
  }

  private int deleteRows() {
    var deleted = rows.size();
    rows.clear();
    return deleted;
  }

  private Meal insertRow(Meal meal) {
    rows.add(meal);
    return meal;
  }

  private CompletableFuture<?> push(int meals) {
    var fresh = IntStream.range(0, meals)
      .mapToObj(index -> Meal.create(UUID.randomUUID(), USER_ID, 1_000L * index,
        40, 120, 4, "[]", false, null))
      .toList();
    return UserCollection.create(repository).replace(USER_ID, fresh);
  }

  @Test
  @Timeout(10)
  void overlappingPushesLeaveOneCopyOfTheCollection() {
    var first = push(3);
    var second = push(3);
    databaseOpen.complete(null);
    CompletableFuture.allOf(first, second).join();
    Assertions.assertEquals(3, rows.size());
  }

  @Test
  @Timeout(10)
  void theLaterPushIsTheOneThatStays() {
    var first = push(3);
    var second = push(2);
    databaseOpen.complete(null);
    CompletableFuture.allOf(first, second).join();
    Assertions.assertEquals(2, rows.size());
  }

  @Test
  @Timeout(10)
  void aFailedPushDoesNotBlockTheNextOne() {
    Mockito.when(repository.deleteAllOfUser(USER_ID))
      .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("down")))
      .thenAnswer(_ -> CompletableFuture.completedFuture(deleteRows()));
    databaseOpen.complete(null);
    var failed = push(3);
    var next = push(1);
    Assertions.assertThrows(Exception.class, failed::join);
    next.join();
    Assertions.assertEquals(1, rows.size());
  }
}
