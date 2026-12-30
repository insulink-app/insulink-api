package de.insulink.api.nutrition.estimate;

import de.insulink.api.nutrition.Product;
import java.util.UUID;
import org.json.JSONObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * The runner gets the prompt pieces and the photos as the stdin message, never
 * a flag of its own choosing: the tools are fixed on the runner's side.
 */
final class MealEstimatePromptTest {
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01};

  private static MealEstimatePrompt prompt(String language) {
    return prompt(language, MealEstimateHistory.empty());
  }

  private static MealEstimatePrompt prompt(
    String language, MealEstimateHistory history
  ) {
    return MealEstimatePrompt.create(
      MealImages.create(List.of(MealImage.create(JPEG))), language,
      MealFoodDatabase.empty(), history);
  }

  /** The earlier meals go in as text between the photos and the ask. */
  @Test
  void theEarlierMealsGoInAsText() {
    var now = 1_800_000_000_000L;
    var photoId = UUID.randomUUID();
    var meal = de.insulink.api.nutrition.Meal.create(UUID.randomUUID(),
      UUID.randomUUID(), now - 600_000, 60, 120, 5,
      "[{\"name\":\"Toast\",\"unit\":\"g\",\"amount\":140,\"carbs\":60,"
        + "\"photo_id\":\"" + photoId + "\"}]", false, null);
    var history = MealEstimateHistory.create(List.of(meal),
      List.of(new MealPhotoSummary(photoId, "Toast", "[]")), now);
    var content = message(prompt("de", history))
      .getJSONObject("message").getJSONArray("content");
    Assertions.assertEquals(3, content.length());
    Assertions.assertTrue(
      content.getJSONObject(1).getString("text").startsWith("Earlier meals:\nm1 | "));
    Assertions.assertTrue(new JSONObject(prompt("de").request()
      .getString("json_schema")).getJSONArray("required").toList()
      .contains("revisions"));
  }

  private static JSONObject message(MealEstimatePrompt prompt) {
    return prompt.request().getJSONObject("message");
  }

  @Test
  void theRequestCarriesThePromptPiecesAndNoFlags() {
    var request = prompt("de").request();
    Assertions.assertEquals(
      Set.of("model", "fallback_model", "json_schema", "system_prompt", "message",
        "web_search"),
      request.keySet());
    Assertions.assertEquals("opus", request.getString("model"));
    Assertions.assertEquals("sonnet", request.getString("fallback_model"));
  }

  @Test
  void thePhotoAndTheLanguageGoOverStdin() {
    var content = message(prompt("de"))
      .getJSONObject("message").getJSONArray("content");
    Assertions.assertEquals(MealImage.create(JPEG).base64(),
      content.getJSONObject(0).getJSONObject("source").getString("data"));
    Assertions.assertTrue(content.getJSONObject(1).getString("text").contains("German"));
  }

  @Test
  void thePackagingIsReadBeforeTheItems() {
    var schema = prompt("de").request().getString("json_schema");
    Assertions.assertTrue(schema.indexOf("visible_text") < schema.indexOf("items"));
    Assertions.assertTrue(new JSONObject(schema).getJSONArray("required").toList()
      .contains("visible_text"));
  }

  @Test
  void thePiecesAreCountedBeforeTheWeight() {
    var schema = prompt("de").request().getString("json_schema");
    Assertions.assertTrue(schema.indexOf("\"count\"") < schema.indexOf("\"grams\""));
    Assertions.assertTrue(schema.indexOf("piece_grams") < schema.indexOf("\"grams\""));
  }

  @Test
  void theAbsorptionIsJudgedAfterTheItemsAndAlwaysAsked() {
    var schema = prompt("de").request().getString("json_schema");
    Assertions.assertTrue(schema.indexOf("\"items\"") < schema.indexOf("\"absorption\""));
    Assertions.assertTrue(new JSONObject(schema).getJSONArray("required").toList()
      .contains("absorption"));
  }

  @Test
  void everyPhotoGoesOverStdinBeforeTheAsk() {
    var second = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x02};
    var images = MealImages.create(List.of(MealImage.create(JPEG), MealImage.create(second)));
    var content = message(MealEstimatePrompt.create(images, "en", MealFoodDatabase.empty(),
        MealEstimateHistory.empty()))
      .getJSONObject("message").getJSONArray("content");
    Assertions.assertEquals(3, content.length());
    Assertions.assertEquals(MealImage.create(second).base64(),
      content.getJSONObject(1).getJSONObject("source").getString("data"));
    Assertions.assertEquals("text", content.getJSONObject(2).getString("type"));
  }

  @Test
  void anUnknownLanguageFallsBackToEnglish() {
    Assertions.assertTrue(message(prompt("fr")).toString().contains("English"));
  }

  @Test
  void carriesTheFoodDatabaseAsData() {
    var product = Product.create(UUID.randomUUID(),
      UUID.randomUUID(), "400", "Country", "Kinder", "g", 23.5, "bar",
      54.0, 31.0, 9.0, 560.0, 0);
    var line = MealEstimatePrompt.create(
      MealImages.create(List.of(MealImage.create(JPEG))), "en",
      MealFoodDatabase.create(List.of(product), List.of(), List.of()),
      MealEstimateHistory.empty()).request().toString();
    Assertions.assertTrue(line.contains("400 | Kinder | Country | 23.5 g | 54.0 | 31.0 | 9.0 | 560.0"));
  }
}
