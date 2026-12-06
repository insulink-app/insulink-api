package de.insulink.api.nutrition.check;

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
 * barcode and shared by every user: product facts are no personal data. A
 * search that found nothing is kept too ({@code found} false), so the same
 * product is not searched again and again.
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
  private String barcode;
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
