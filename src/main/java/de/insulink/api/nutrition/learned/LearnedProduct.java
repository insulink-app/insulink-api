package de.insulink.api.nutrition.learned;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.json.JSONObject;

import java.util.Locale;
import java.util.UUID;

/**
 * A branded product a meal estimate looked up on the web, with its nutrition
 * per 100 g or ml, so the user's next estimate needs no search for it.
 *
 * A table of its own, not {@code nutrition_products}: the app replaces that list
 * with every sync and would drop a row it does not know. Kept per user, since
 * the name comes from their photo.
 */
@Entity
@Table(name = "nutrition_learned_products")
@Getter
@Accessors(fluent = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(staticName = "create")
public class LearnedProduct {
  /** How far the energy may be off the one its nutrients add up to. */
  private static final double ENERGY_TOLERANCE = 0.3;
  /** Nearly energy-free products miss any share, so this many kcal are fine. */
  private static final double ENERGY_SLACK = 15;
  private static final int MAXIMUM_NAME_LENGTH = 100;

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;
  @Column(name = "brand", nullable = false)
  private String brand;
  @Column(name = "name", nullable = false)
  private String name;
  /** The weight of one piece, null for food without pieces. */
  @Column(name = "piece_grams")
  private Double pieceGrams;
  @Column(name = "carbs", nullable = false)
  private double carbs;
  @Column(name = "fat", nullable = false)
  private double fat;
  @Column(name = "protein", nullable = false)
  private double protein;
  @Column(name = "kcal", nullable = false)
  private double kcal;
  @Column(name = "learned_at", nullable = false)
  private long learnedAt;

  /** Reads one item of an estimate, scaled from its weight to 100 g. */
  public static LearnedProduct fromItem(UUID userId, JSONObject item) {
    var per100 = 100 / item.getDouble("grams");
    var pieceGrams = item.optDouble("piece_grams", 0);
    return create(UUID.randomUUID(), userId, plain(item.optString("brand")),
      plain(item.getString("name")), pieceGrams > 0 ? pieceGrams : null,
      item.getDouble("carbs") * per100, item.getDouble("fat") * per100,
      item.getDouble("protein") * per100, item.getDouble("kcal") * per100,
      System.currentTimeMillis());
  }

  /** One line of the food database has no room for its own separators. */
  private static String plain(String text) {
    var line = text.replaceAll("[|\\s\\p{Cntrl}]+", " ").strip();
    return line.substring(0, Math.min(MAXIMUM_NAME_LENGTH, line.length()));
  }

  /**
   * Whether the values can be a real product's. They end up in every later
   * estimate and so in a dose, so a misread label (per piece instead of per
   * 100 g, kJ instead of kcal) is better looked up again than kept.
   */
  public boolean plausible() {
    var energy = 4 * carbs + 4 * protein + 9 * fat;
    return Double.isFinite(energy) && !name.isBlank() && !brand.isBlank()
      && carbs + fat + protein <= 100
      && Math.abs(energy - kcal) <= Math.max(ENERGY_SLACK, ENERGY_TOLERANCE * energy);
  }

  public boolean sameProduct(LearnedProduct other) {
    return key().equals(other.key());
  }

  /** These values under the id of {@code known}, so saving updates its row. */
  public LearnedProduct replacing(LearnedProduct known) {
    return create(known.id, userId, brand, name, pieceGrams, carbs, fat,
      protein, kcal, learnedAt);
  }

  private String key() {
    return (brand + " " + name).toLowerCase(Locale.ROOT)
      .replaceAll("[^\\p{L}\\p{N}]+", " ");
  }
}
