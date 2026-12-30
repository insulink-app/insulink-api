package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeReply;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The CLI's reply to a meal photo (see {@link ClaudeReply}): the estimate from
 * its structured output, or the usage limit that refused the run.
 */
public final class MealEstimateReply {
  private final ClaudeReply reply;

  private MealEstimateReply(ClaudeReply reply) {
    this.reply = reply;
  }

  public static MealEstimateReply create(String stdout) {
    return new MealEstimateReply(ClaudeReply.create(stdout));
  }

  public Optional<MealEstimate> estimate() {
    return reply.structuredOutput().flatMap(this::parseEstimate);
  }

  /**
   * The usage limit, when the CLI reported one refusing the run: a
   * {@code rate_limit_event} with status {@code rejected}, whose
   * {@code resetsAt} is epoch seconds.
   */
  public Optional<MealEstimateLimit> limit() {
    return reply.events()
      .filter(line -> "rate_limit_event".equals(line.optString("type")))
      .map(line -> line.optJSONObject("rate_limit_info"))
      .filter(info -> info != null && "rejected".equals(info.optString("status")))
      .map(info -> new MealEstimateLimit(info.optLong("resetsAt") * 1000))
      .reduce((first, last) -> last);
  }

  /** The model that answered this run, see {@link ClaudeReply#model()}. */
  public Optional<String> model() {
    return reply.model();
  }

  /**
   * What this run said, for the log of AI judgements: its totals and its
   * absorption, or only that it did not answer. A run stopped because two
   * others already agreed counts as unanswered.
   */
  public Map<String, Object> runInformation() {
    return estimate().map(this::runInformation)
      .orElseGet(() -> Map.of("answered", false));
  }

  private Map<String, Object> runInformation(MealEstimate estimate) {
    var information = new HashMap<String, Object>(Map.of("answered", true,
      "carbs", estimate.carbs(), "fat", estimate.fat()));
    if (estimate.absorption() != null) {
      information.put("absorption", estimate.absorption().information());
    }
    return information;
  }

  /**
   * The earlier meals this run says were logged wrongly, as the model wrote
   * them ({@code meal}, {@code carbs}, {@code reason}). Claims, not yet
   * checked: {@link MealEstimateHistory#revision} decides which hold.
   */
  public List<JSONObject> revisions() {
    return reply.structuredOutput().map(output -> output.optJSONArray("revisions"))
      .stream().flatMap(this::objects).toList();
  }

  /** The barcodes of the food database entries the items were taken from. */
  public List<String> databaseBarcodes() {
    return items().map(item -> item.optString("database_barcode"))
      .filter(barcode -> !barcode.isBlank()).toList();
  }

  /**
   * The items whose nutrition the model says it found online. None when the run
   * made no search: then the claim is wrong and the values are its memory.
   */
  public List<JSONObject> webItems() {
    if (!searched()) {
      return List.of();
    }
    return items().filter(item -> "web".equals(item.optString("source")))
      .filter(item -> item.optString("database_barcode").isBlank()).toList();
  }

  /**
   * Where an item's nutrition comes from, as far as the run backs the model's
   * claim: a database entry needs its barcode and a web value a search that
   * ran. A learned entry was found on the web earlier. Anything else is an
   * estimate, so the user never trusts a number more than it deserves.
   */
  private String backedSource(JSONObject item) {
    var barcode = item.optString("database_barcode");
    if (!barcode.isBlank()) {
      return barcode.startsWith(MealFoodDatabase.LEARNED_PREFIX) ? "web" : "database";
    }
    var claimed = item.optString("source");
    var backed = "packaging".equals(claimed) || "web".equals(claimed) && searched();
    return backed ? claimed : "estimate";
  }

  private Stream<JSONObject> items() {
    return reply.structuredOutput().map(output -> output.optJSONArray("items"))
      .stream().flatMap(this::objects);
  }

  private boolean searched() {
    return reply.events()
      .filter(line -> "assistant".equals(line.optString("type")))
      .map(line -> line.optJSONObject("message"))
      .filter(Objects::nonNull)
      .map(message -> message.optJSONArray("content"))
      .filter(Objects::nonNull)
      .flatMap(this::objects)
      .anyMatch(block -> "tool_use".equals(block.optString("type"))
        && "WebSearch".equals(block.optString("name")));
  }

  private Stream<JSONObject> objects(JSONArray array) {
    return IntStream.range(0, array.length()).mapToObj(array::optJSONObject)
      .filter(Objects::nonNull);
  }

  /** See {@link ClaudeReply#lastLine()}. */
  public String lastLine() {
    return reply.lastLine();
  }

  private Optional<MealEstimate> parseEstimate(JSONObject output) {
    try {
      objects(output.getJSONArray("items"))
        .forEach(item -> item.put("source", backedSource(item)));
      return Optional.of(MealEstimate.fromJson(output));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }
}
