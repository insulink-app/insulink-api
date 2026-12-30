package de.insulink.api.nutrition.estimate;

import lombok.RequiredArgsConstructor;

import org.json.JSONArray;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * The replies of the runs on one meal's photos. One run alone scatters: the
 * same plate photographed twice came back a good deal apart, so several run
 * at once and the one in the middle is kept.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealEstimateReplies {
  /**
   * How far apart two runs may be and still agree, in grams of carbohydrates:
   * half a unit of insulin at 10 g per unit.
   */
  private static final double AGREEMENT = 5;

  private final List<MealEstimateReply> replies;

  /**
   * Whether two runs are close enough that no further one is worth waiting for.
   * The median of three lies between any two of them, so the lower of an
   * agreeing pair, which {@link #median()} keeps, is at most {@link #AGREEMENT}
   * off it.
   */
  public boolean agree() {
    var carbs = replies.stream().flatMap(reply -> reply.estimate().stream())
      .mapToDouble(MealEstimate::carbs).sorted().toArray();
    return IntStream.range(1, carbs.length)
      .anyMatch(index -> carbs[index] - carbs[index - 1] <= AGREEMENT);
  }

  /**
   * The answered reply whose carbohydrates lie in the middle, as they set the
   * dose; of two answers the lower one, the smaller dose being the safer
   * error. Empty when none answered. A whole run is kept, not a median per
   * food: runs name and split the foods differently, so their items do not
   * line up.
   */
  public Optional<MealEstimateReply> median() {
    var answered = replies.stream()
      .filter(reply -> reply.estimate().isPresent())
      .sorted(Comparator.comparingDouble(reply -> reply.estimate().orElseThrow().carbs()))
      .toList();
    if (answered.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(answered.get((answered.size() - 1) / 2));
  }

  /**
   * The revisions of earlier meals the {@code kept} run made that another run
   * made too and {@code history} lets through. The other runs' values for the
   * same meal are the second opinions a revision needs. A meal the run names
   * twice is revised once, by its first claim: the app adds every revision it
   * is handed to the dose, so a repeated one would count twice.
   */
  public List<MealRevision> revisions(
    MealEstimateReply kept, MealEstimateHistory history
  ) {
    var named = new HashSet<String>();
    return kept.revisions().stream()
      .filter(claim -> named.add(claim.optString("meal")))
      .flatMap(claim -> history.revision(claim,
        secondOpinions(kept, claim.optString("meal"))).stream())
      .toList();
  }

  private List<Double> secondOpinions(MealEstimateReply kept, String meal) {
    return replies.stream().filter(reply -> reply != kept)
      .flatMap(reply -> reply.revisions().stream())
      .filter(claim -> meal.equals(claim.optString("meal")))
      .map(claim -> claim.optDouble("carbs")).toList();
  }

  /** What each run said, in the order they arrived, as a JSON array. */
  public String runsJson() {
    return new JSONArray(replies.stream().map(MealEstimateReply::runInformation)
      .toList()).toString();
  }

  /**
   * Why no run answered: the usage limit when one hit it, else what the first
   * CLI said.
   */
  public IllegalStateException failure() {
    return replies.stream().flatMap(reply -> reply.limit().stream()).findFirst()
      .map(IllegalStateException.class::cast)
      .orElseGet(() -> new IllegalStateException(
        "no estimate, CLI said: " + replies.getFirst().lastLine()));
  }
}
