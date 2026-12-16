package de.insulink.api.nutrition.estimate;

import lombok.RequiredArgsConstructor;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The replies of the runs on one meal's photos. One run alone scatters: the
 * same plate photographed twice came back a good deal apart, so several run
 * at once and the one in the middle is kept.
 */
@RequiredArgsConstructor(staticName = "create")
public final class MealEstimateReplies {
  private final List<MealEstimateReply> replies;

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
