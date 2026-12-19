package de.insulink.api.nutrition.estimate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The CLI's stdout is several stream-json lines; only a successful result line
 * with schema-checked output may become an estimate. Anything else (a usage
 * limit, an expired token, a killed run) must come out empty so the endpoint
 * answers with an error instead of zeros.
 */
final class MealEstimateReplyTest {
  private static final String INIT = "{\"type\":\"system\",\"subtype\":\"init\"}";
  private static final String RESULT = "{\"type\":\"result\",\"is_error\":false,"
    + "\"structured_output\":{\"name\":\"Brot mit Banane\",\"items\":["
    + "{\"name\":\"Mischbrot\",\"grams\":45,\"carbs\":19,\"fat\":0.5,"
    + "\"protein\":3,\"kcal\":95},"
    + "{\"name\":\"Banane\",\"grams\":120,\"carbs\":25,\"fat\":0.2,"
    + "\"protein\":1.3,\"kcal\":107}]}}";

  @Test
  void theResultLineBecomesTheEstimate() {
    var estimate = MealEstimateReply.create(INIT + "\n" + RESULT + "\n")
      .estimate().orElseThrow();
    Assertions.assertEquals("Brot mit Banane", estimate.name());
    Assertions.assertEquals(2, estimate.items().size());
    Assertions.assertEquals("Banane", estimate.items().get(1).name());
  }

  @Test
  void theTotalsAreTheSumsOfTheItems() {
    var estimate = MealEstimateReply.create(RESULT).estimate().orElseThrow();
    Assertions.assertEquals(165, estimate.grams());
    Assertions.assertEquals(44, estimate.carbs());
    Assertions.assertEquals(202, estimate.kcal());
  }

  @Test
  void anEstimateWithoutAbsorptionHasNone() {
    var estimate = MealEstimateReply.create(RESULT).estimate().orElseThrow();
    Assertions.assertNull(estimate.absorption());
    Assertions.assertFalse(estimate.information().containsKey("absorption"));
  }

  @Test
  void theAbsorptionRidesWithTheEstimate() {
    var slow = RESULT.replace("\"name\":\"Brot mit Banane\",",
      "\"name\":\"Brot mit Banane\",\"absorption\":{\"speed\":\"slow\","
        + "\"now_percent\":50,\"over_minutes\":90,\"reason\":\"Fett\"},");
    var estimate = MealEstimateReply.create(slow).estimate().orElseThrow();
    Assertions.assertEquals(50, estimate.absorption().nowPercent());
    Assertions.assertEquals(
      java.util.Map.of("speed", "slow", "now_percent", 50, "over_minutes", 90,
        "reason", "Fett"),
      estimate.information().get("absorption"));
  }

  @Test
  void anErrorResultGivesNoEstimate() {
    var failed = RESULT.replace("\"is_error\":false", "\"is_error\":true");
    Assertions.assertTrue(MealEstimateReply.create(failed).estimate().isEmpty());
  }

  @Test
  void aResultWithoutStructuredOutputGivesNoEstimate() {
    var plain = "{\"type\":\"result\",\"is_error\":false,\"result\":\"limit\"}";
    Assertions.assertTrue(MealEstimateReply.create(plain).estimate().isEmpty());
  }

  @Test
  void aKilledRunWithAHalfLineGivesNoEstimate() {
    var cut = INIT + "\n" + RESULT.substring(0, 40);
    Assertions.assertTrue(MealEstimateReply.create(cut).estimate().isEmpty());
  }

  @Test
  void theLastLineSaysWhyThereIsNoEstimate() {
    var refused = INIT + "\n{\"type\":\"result\",\"result\":\"Not logged in\"}\n";
    Assertions.assertTrue(MealEstimateReply.create(refused).lastLine()
      .contains("Not logged in"));
  }

  @Test
  void aRejectedRateLimitEventIsTheLimitWithItsResetInMilliseconds() {
    var refused = INIT + "\n{\"type\":\"rate_limit_event\",\"rate_limit_info\":"
      + "{\"status\":\"rejected\",\"resetsAt\":1763650800,"
      + "\"rateLimitType\":\"five_hour\"}}\n"
      + "{\"type\":\"result\",\"is_error\":true}\n";
    var limit = MealEstimateReply.create(refused).limit().orElseThrow();
    Assertions.assertEquals(1763650800000L, limit.resetsAt());
  }

  @Test
  void anAllowedRateLimitEventIsNoLimit() {
    var allowed = "{\"type\":\"rate_limit_event\",\"rate_limit_info\":"
      + "{\"status\":\"allowed_warning\",\"resetsAt\":1763650800}}";
    Assertions.assertTrue(MealEstimateReply.create(allowed).limit().isEmpty());
  }

  /** Without a search in the stream, "web" is only the model's word for it. */
  @Test
  void webItemsNeedASearchThatRan() {
    var answer = RESULT.replace("\"kcal\":95}", "\"kcal\":95,\"source\":\"web\"}");
    var search = "{\"type\":\"assistant\",\"message\":{\"content\":["
      + "{\"type\":\"tool_use\",\"name\":\"WebSearch\",\"input\":{}}]}}";
    Assertions.assertTrue(MealEstimateReply.create(answer).webItems().isEmpty());
    var found = MealEstimateReply.create(search + "\n" + answer).webItems();
    Assertions.assertEquals(1, found.size());
    Assertions.assertEquals("Mischbrot", found.getFirst().getString("name"));
  }

  private static String source(String fields, boolean searched) {
    var answer = RESULT.replace("\"kcal\":95}", "\"kcal\":95," + fields + "}");
    var search = "{\"type\":\"assistant\",\"message\":{\"content\":["
      + "{\"type\":\"tool_use\",\"name\":\"WebSearch\",\"input\":{}}]}}\n";
    return MealEstimateReply.create(searched ? search + answer : answer)
      .estimate().orElseThrow().items().getFirst().source();
  }

  /** The user trusts a number by its source, so a claim has to be backed. */
  @Test
  void aSourceTheRunDoesNotBackIsAnEstimate() {
    Assertions.assertEquals("web", source("\"source\":\"web\"", true));
    Assertions.assertEquals("estimate", source("\"source\":\"web\"", false));
    Assertions.assertEquals("estimate", source("\"source\":\"database\"", false));
    Assertions.assertEquals("packaging", source("\"source\":\"packaging\"", false));
    Assertions.assertEquals("database",
      source("\"source\":\"database\",\"database_barcode\":\"4008400\"", false));
    Assertions.assertEquals("web",
      source("\"source\":\"database\",\"database_barcode\":\"web-1\"", false));
  }
}
