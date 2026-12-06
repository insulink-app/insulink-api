package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.check.ProductCheck;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

/** A web-checked product lends its values, an unchecked used one is queued. */
final class MealFoodDatabaseTest {
  private static Product product(String barcode) {
    return Product.create(UUID.randomUUID(), UUID.randomUUID(), barcode, "Bar",
      "Brand", "g", null, "", 50.0, 20.0, 5.0, 400.0, 0);
  }

  @Test
  void aFoundCheckReplacesTheSavedValues() {
    var check = ProductCheck.create("1", true, 60.0, 25.0, 6.0, 480.0, 0L);
    var text = MealFoodDatabase.create(List.of(product("1")), List.of(check)).text();
    Assertions.assertEquals("1 | Brand | Bar | - | 60.0 | 25.0 | 6.0 | 480.0", text);
  }

  @Test
  void aCheckThatFoundNothingKeepsTheSavedValues() {
    var check = ProductCheck.create("1", false, 0, 0, 0, 0, 0L);
    var text = MealFoodDatabase.create(List.of(product("1")), List.of(check)).text();
    Assertions.assertTrue(text.endsWith("50.0 | 20.0 | 5.0 | 400.0"));
  }

  @Test
  void onlyUsedProductsWithoutACheckAreUnchecked() {
    var check = ProductCheck.create("1", true, 1, 1, 1, 1, 0L);
    var foods = MealFoodDatabase.create(
      List.of(product("1"), product("2"), product("3")), List.of(check));
    var unchecked = foods.unchecked(List.of("1", "2"));
    Assertions.assertEquals(List.of("2"), unchecked.stream().map(Product::barcode).toList());
  }
}
