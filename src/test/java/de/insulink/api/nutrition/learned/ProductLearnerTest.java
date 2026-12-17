package de.insulink.api.nutrition.learned;

import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** What is kept here ends up in later doses, so the refusals matter most. */
final class ProductLearnerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private final LearnedProductRepository repository =
    Mockito.mock(LearnedProductRepository.class);
  private final ProductLearner learner = ProductLearner.create(repository);

  @BeforeEach
  void stubStorage() {
    knows(List.of());
    Mockito.when(repository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
  }

  private void knows(List<LearnedProduct> products) {
    Mockito.when(repository.findByUserIdAndLearnedAtGreaterThanOrderByLearnedAtDesc(
      Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(products));
  }

  /** Two bars of 20 g with 10 g of carbohydrates each. */
  private static JSONObject bars() {
    return new JSONObject().put("name", "Bar").put("brand", "Brand")
      .put("grams", 40).put("piece_grams", 20).put("carbs", 20).put("fat", 12)
      .put("protein", 4).put("kcal", 204);
  }

  private LearnedProduct saved() {
    var saved = ArgumentCaptor.forClass(LearnedProduct.class);
    Mockito.verify(repository).save(saved.capture());
    return saved.getValue();
  }

  private void refuses(JSONObject item) {
    learner.learnLater(USER_ID, List.of(item));
    Mockito.verify(repository, Mockito.never()).save(Mockito.any());
  }

  @Test
  void keepsTheValuesPer100Grams() {
    learner.learnLater(USER_ID, List.of(bars()));
    Assertions.assertEquals(50, saved().carbs(), 1e-9);
    Assertions.assertEquals(510, saved().kcal(), 1e-9);
    Assertions.assertEquals(20, saved().pieceGrams());
  }

  @Test
  void theSameProductUpdatesItsRow() {
    var known = LearnedProduct.create(UUID.randomUUID(), USER_ID, "BRAND", "bar",
      null, 40, 30, 10, 470, 0L);
    knows(List.of(known));
    learner.learnLater(USER_ID, List.of(bars()));
    Assertions.assertEquals(known.id(), saved().id());
    Assertions.assertEquals(50, saved().carbs(), 1e-9);
  }

  @Test
  void refusesEnergyThatDoesNotFitTheNutrients() {
    refuses(bars().put("kcal", 853));
  }

  @Test
  void refusesMoreNutrientsThanWeight() {
    refuses(bars().put("carbs", 35).put("kcal", 264));
  }

  @Test
  void refusesAWeightlessOrUnbrandedItem() {
    refuses(bars().put("grams", 0));
    refuses(bars().put("brand", ""));
  }

  @Test
  void aNameCannotBreakTheDatabaseLine() {
    learner.learnLater(USER_ID, List.of(bars().put("name", "Bar |\n9 | x")));
    Assertions.assertEquals("Bar 9 x", saved().name());
  }
}
