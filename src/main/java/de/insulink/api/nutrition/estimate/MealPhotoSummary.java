package de.insulink.api.nutrition.estimate;

import java.util.UUID;

/**
 * A {@link MealPhoto} without its image: the estimate it was stored with, read
 * for the history of earlier meals, where loading every JPEG would be waste.
 * {@code items} is null on rows from before the per-food breakdown was kept.
 */
public record MealPhotoSummary(UUID id, String name, String items) {
}
