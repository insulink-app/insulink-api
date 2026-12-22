package de.insulink.api.nutrition.check;

import de.insulink.api.nutrition.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * A product's nutrition per 100 g or ml as a web search confirmed it, keyed by
 * its owner and barcode ({@link Product#checkKey()}). The search runs on the
 * name and brand the owner typed, so its answer is theirs alone and never
 * lends its values to another account. A search that found nothing is kept too
 * ({@code found} false), so the same product is not searched again and again.
 *
 * The key lives in the column named {@code barcode}, which held the bare
 * barcode while checks were shared. Those older rows match no key any more.
 */
@Entity
@Table(name = "nutrition_product_checks")
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public class ProductCheck {
  @Id
  @Column(name = "barcode", nullable = false, updatable = false)
  private String checkKey;
  @Column(name = "found", nullable = false)
  private boolean found;
  @Column(name = "carbs", nullable = false)
  private double carbs;
  @Column(name = "fat", nullable = false)
  private double fat;
  @Column(name = "protein", nullable = false)
  private double protein;
  @Column(name = "kcal", nullable = false)
  private double kcal;
  @Column(name = "checked_at", nullable = false)
  private long checkedAt;
}
