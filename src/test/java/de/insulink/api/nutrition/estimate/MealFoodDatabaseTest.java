package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.check.ProductCheck;
import de.insulink.api.nutrition.learned.LearnedProduct;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/** A web-checked product lends its values, an unchecked used one is queued. */
final class MealFoodDatabaseTest {
  private static final UUID USER_ID = UUID.randomUUID();

  private static Product product(String barcode) {
    return Product.create(UUID.randomUUID(), USER_ID, barcode, "Bar",
      "Brand", "g", null, "", 50.0, 20.0, 5.0, 400.0, 0);
  }

  @Test
  void aFoundCheckReplacesTheSavedValues() {
    var check = ProductCheck.create(product("1").checkKey(), true, 60.0, 25.0, 6.0, 480.0, 0L);
    var text = MealFoodDatabase.create(List.of(product("1")), List.of(check), List.of()).text();
    Assertions.assertEquals("1 | Brand | Bar | - | 60.0 | 25.0 | 6.0 | 480.0", text);
  }

  @Test
  void aCheckThatFoundNothingKeepsTheSavedValues() {
    var check = ProductCheck.create(product("1").checkKey(), false, 0, 0, 0, 0, 0L);
    var text = MealFoodDatabase.create(List.of(product("1")), List.of(check), List.of()).text();
    Assertions.assertTrue(text.endsWith("50.0 | 20.0 | 5.0 | 400.0"));
  }

  @Test
  void onlyUsedProductsWithoutACheckAreUnchecked() {
    var check = ProductCheck.create(product("1").checkKey(), true, 1, 1, 1, 1, 0L);
    var foods = MealFoodDatabase.create(
      List.of(product("1"), product("2"), product("3")), List.of(check), List.of());
    var unchecked = foods.unchecked(List.of("1", "2"));
    Assertions.assertEquals(List.of("2"), unchecked.stream().map(Product::barcode).toList());
  }

  @Test
  void learnedProductsFollowTheScannedOnes() {
    var id = UUID.randomUUID();
    var learned = LearnedProduct.create(id, UUID.randomUUID(), "Ferrero",
      "Bueno Mini", 5.4, 49.5, 37.3, 8.6, 572, 0L);
    var foods = MealFoodDatabase.create(List.of(product("1")), List.of(),
      List.of(learned));
    var lines = foods.text().split("\n");
    Assertions.assertTrue(lines[0].startsWith("1 | "));
    Assertions.assertEquals("web-" + id
      + " | Ferrero | Bueno Mini | 5.4 g | 49.5 | 37.3 | 8.6 | 572.0", lines[1]);
    Assertions.assertTrue(foods.unchecked(List.of("web-" + id)).isEmpty());
  }

  /** A check belongs to the account whose product triggered it. */
  @Test
  void aCheckOfAnotherAccountLendsNothingAndLeavesTheProductUnchecked() {
    var foreign = Product.create(UUID.randomUUID(), UUID.randomUUID(), "1", "Bar",
      "Brand", "g", null, "", 50.0, 20.0, 5.0, 400.0, 0);
    var check = ProductCheck.create(foreign.checkKey(), true, 60.0, 25.0, 6.0, 480.0, 0L);
    var foods = MealFoodDatabase.create(List.of(product("1")), List.of(check), List.of());
    Assertions.assertTrue(foods.text().endsWith("50.0 | 20.0 | 5.0 | 400.0"));
    Assertions.assertEquals(1, foods.unchecked(List.of("1")).size());
  }
}
