package de.insulink.api.nutrition.estimate;

import de.insulink.api.claude.ClaudeReply;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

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

  /** The barcodes of the food database entries the items were taken from. */
  public List<String> databaseBarcodes() {
    return reply.structuredOutput().map(output -> output.optJSONArray("items"))
      .stream().flatMap(items -> IntStream.range(0, items.length())
        .mapToObj(index -> items.getJSONObject(index)
          .optString("database_barcode")))
      .filter(barcode -> !barcode.isBlank()).toList();
  }

  /** See {@link ClaudeReply#lastLine()}. */
  public String lastLine() {
    return reply.lastLine();
  }

  private Optional<MealEstimate> parseEstimate(JSONObject output) {
    try {
      return Optional.of(MealEstimate.fromJson(output));
    } catch (JSONException _) {
      return Optional.empty();
    }
  }
}
