package de.insulink.api.nutrition.estimate;

import de.insulink.api.ai.AiOrigin;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.With;
import lombok.experimental.Accessors;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;

/**
 * What Claude reckons is on the plate: a short name for the meal and every food
 * on it as a {@link MealEstimateItem}. The totals are the sums of the items, so
 * they can never disagree with the breakdown the user sees. A guess to be
 * checked by the user, never a dose input on its own. No items means no food.
 * {@code absorption} is null when the model gave none, as for every estimate
 * stored before it existed. {@code revisions} are its second looks at earlier
 * meals ({@link MealRevision}); they are not stored with the photo.
 */
@Getter
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class MealEstimate {
  private final String name;
  private final List<MealEstimateItem> items;
  @With
  private final MealAbsorption absorption;
  /** Which model and prompt gave it; null for one read back from storage. */
  @With
  private final AiOrigin origin;
  /** What every run said, as a JSON array; null when read back from storage. */
  @With
  private final String runs;
  @With
  private final List<MealRevision> revisions;

  public static MealEstimate create(String name, List<MealEstimateItem> items) {
    return new MealEstimate(name, items, null, null, null, List.of());
  }

  /** Reads the structured output the CLI validated against the schema. */
  public static MealEstimate fromJson(JSONObject json) {
    return create(json.getString("name"), parseItems(json.getJSONArray("items")))
      .withAbsorption(Optional.ofNullable(json.optJSONObject("absorption"))
        .flatMap(MealAbsorption::fromJson).orElse(null));
  }

  /** The items of a JSON array, as the schema and {@link #itemsJson()} write them. */
  public static List<MealEstimateItem> parseItems(JSONArray array) {
    return IntStream.range(0, array.length())
      .mapToObj(index -> MealEstimateItem.fromJson(array.getJSONObject(index)))
      .toList();
  }

  public double grams() {
    return total(MealEstimateItem::grams);
  }

  public double carbs() {
    return total(MealEstimateItem::carbs);
  }

  public double fat() {
    return total(MealEstimateItem::fat);
  }

  public double protein() {
    return total(MealEstimateItem::protein);
  }

  public double kcal() {
    return total(MealEstimateItem::kcal);
  }

  /** The items as a JSON array, the form they are stored in. */
  public String itemsJson() {
    return new JSONArray(items.stream().map(MealEstimateItem::information).toList())
      .toString();
  }

  /**
   * The totals and the items as the snake_case response fields, with the
   * absorption when there is one.
   */
  public Map<String, Object> information() {
    var information = new HashMap<String, Object>(Map.of("name", name,
      "grams", grams(), "carbs", carbs(), "fat", fat(), "protein", protein(),
      "kcal", kcal()));
    information.put("items",
      items.stream().map(MealEstimateItem::information).toList());
    if (absorption != null) {
      information.put("absorption", absorption.information());
    }
    return information;
  }

  /** The revisions as the response's {@code revisions} array. */
  public List<Map<String, Object>> revisionsInformation() {
    return revisions.stream().map(MealRevision::information).toList();
  }

  /**
   * Everything the model said, for the log of AI judgements: the answer the
   * app got, plus the runs it was picked from.
   */
  public JSONObject advice() {
    return new JSONObject(information())
      .put("revisions", revisionsInformation())
      .put("runs", new JSONArray(runs == null ? "[]" : runs));
  }

  private double total(ToDoubleFunction<MealEstimateItem> nutrient) {
    return items.stream().mapToDouble(nutrient).sum();
  }
}
