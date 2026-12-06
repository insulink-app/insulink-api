package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Product;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The user's own food database (the products the app scanned or saved) as a
 * text block for the estimate. A product the model finds here needs no web
 * search, which is the slowest step of an estimate.
 * ponytail: the first {@link #MAXIMUM} products by the user's order; a name
 * match against the photo's visible text if the list ever outgrows that.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealFoodDatabase {
  private static final int MAXIMUM = 300;

  private final List<Product> products;

  public static MealFoodDatabase empty() {
    return create(List.of());
  }

  public boolean isEmpty() {
    return products.isEmpty();
  }

  /** One line per product: brand, name, serving, then nutrition per 100 g or ml. */
  public String text() {
    return products.stream().limit(MAXIMUM).map(this::line)
      .collect(Collectors.joining("\n"));
  }

  private String line(Product product) {
    var serving = product.serving() == null ? "-"
      : format(product.serving()) + " " + product.unit();
    return String.join(" | ", product.brand(), product.name(), serving,
      format(product.carbs()), format(product.fat()), format(product.protein()),
      format(product.kcal()));
  }

  private String format(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }
}
