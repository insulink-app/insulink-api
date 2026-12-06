package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.check.ProductCheck;
import lombok.RequiredArgsConstructor;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The user's own food database (the products the app scanned or saved) as a
 * text block for the estimate. A product the model finds here needs no web
 * search, which is the slowest step of an estimate. Where a web check of the
 * product found it ({@link ProductCheck}), its values replace the saved ones;
 * a product without a check is checked after the estimate
 * ({@link #unchecked(Collection)}).
 * ponytail: the first {@link #MAXIMUM} products by the user's order; a name
 * match against the photo's visible text if the list ever outgrows that.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealFoodDatabase {
  private static final int MAXIMUM = 300;

  private final List<Product> products;
  private final Map<String, ProductCheck> checks;

  public static MealFoodDatabase create(
    List<Product> products, Collection<ProductCheck> checks
  ) {
    return create(products, checks.stream()
      .collect(Collectors.toMap(ProductCheck::barcode, Function.identity())));
  }

  public static MealFoodDatabase empty() {
    return create(List.of(), Map.of());
  }

  public boolean isEmpty() {
    return products.isEmpty();
  }

  /** One line per product: barcode, brand, name, serving, nutrition per 100. */
  public String text() {
    return products.stream().limit(MAXIMUM).map(this::line)
      .collect(Collectors.joining("\n"));
  }

  /** The products among {@code barcodes} that no web check has looked at yet. */
  public List<Product> unchecked(Collection<String> barcodes) {
    return products.stream()
      .filter(product -> barcodes.contains(product.barcode()))
      .filter(product -> !checks.containsKey(product.barcode()))
      .toList();
  }

  private String line(Product product) {
    var serving = product.serving() == null ? "-"
      : format(product.serving()) + " " + product.unit();
    var check = checks.get(product.barcode());
    var nutrition = check != null && check.found()
      ? List.of(check.carbs(), check.fat(), check.protein(), check.kcal())
      : List.of(product.carbs(), product.fat(), product.protein(), product.kcal());
    return String.join(" | ", product.barcode(), product.brand(),
      product.name(), serving, nutrition.stream().map(this::format)
        .collect(Collectors.joining(" | ")));
  }

  private String format(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }
}
