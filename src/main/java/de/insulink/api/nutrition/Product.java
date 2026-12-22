package de.insulink.api.nutrition;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.UUID;

/**
 * A product in the user's food database with its per-100 g/ml nutrition, keyed
 * for the app by {@code barcode}. {@code serving} is the natural serving size in
 * the product's unit (nullable). {@code orderIndex} preserves the user's order
 * across the round trip. Synced replace-all like the meals; the nutrition is
 * the one part the server writes too, after a web check ({@link #checked}).
 */
@Entity
@Table(name = "nutrition_products")
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public final class Product {
  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false)
  private UUID userId;
  @Column(name = "barcode", nullable = false, updatable = false)
  private String barcode;
  @Column(name = "name", nullable = false, updatable = false)
  private String name;
  @Column(name = "brand", nullable = false, updatable = false)
  private String brand;
  @Column(name = "unit", nullable = false, updatable = false)
  private String unit;
  @Column(name = "serving", updatable = false)
  private Double serving;
  @Column(name = "serving_label", nullable = false, updatable = false)
  private String servingLabel;
  @Column(name = "carbs", nullable = false)
  private double carbs;
  @Column(name = "fat", nullable = false)
  private double fat;
  @Column(name = "protein", nullable = false)
  private double protein;
  @Column(name = "kcal", nullable = false)
  private double kcal;
  @Column(name = "order_index", nullable = false, updatable = false)
  private int orderIndex;

  /**
   * Whether the barcode is a retail code (EAN-8 up to GTIN-14). Only those are
   * looked up on the web: a product saved by hand carries a made-up key.
   */
  public boolean hasRetailBarcode() {
    return barcode.matches("\\d{8,14}");
  }

  /**
   * The key of this product's web check: the owner and the barcode, so the
   * check one account triggered never reaches another account's products.
   */
  public String checkKey() {
    return userId + ":" + barcode;
  }

  /**
   * This product with nutrition per 100 g or ml a web check confirmed, same id,
   * so saving it updates the row and the app adopts it on its next pull.
   */
  public Product checked(double checkedCarbs, double checkedFat,
    double checkedProtein, double checkedKcal) {
    return create(id, userId, barcode, name, brand, unit, serving, servingLabel,
      checkedCarbs, checkedFat, checkedProtein, checkedKcal, orderIndex);
  }
}
