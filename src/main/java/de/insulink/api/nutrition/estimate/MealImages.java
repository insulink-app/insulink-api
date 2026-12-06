package de.insulink.api.nutrition.estimate;

import de.insulink.api.web.request.ApiRequestBody;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * The photos of one meal as the app sent them: {@code images}, one to
 * {@link #MAXIMUM} views of the same plate (a single photo, or frames the app
 * took from a short video around it), or the single {@code image} an older app
 * still sends. Six frames of about 300 KB stay under the proxy's 6 MB body cap
 * once base64 encoded. Valid only
 * when there is at least one and every one is a valid {@link MealImage}.
 */
@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(staticName = "create")
public final class MealImages {
  public static final int MAXIMUM = 6;

  private final List<MealImage> images;

  /** Reads {@code images}, or {@code image} from an app that sends only one. */
  public static MealImages fromBody(ApiRequestBody body) {
    if (!body.has("images")) {
      return create(List.of(MealImage.fromBase64(body.getString("image"))));
    }
    return create(body.getList("images").stream()
      .map(String::valueOf).map(MealImage::fromBase64).toList());
  }

  public boolean valid() {
    return !images.isEmpty() && images.size() <= MAXIMUM
      && images.stream().allMatch(MealImage::valid);
  }

  /** The view kept with the estimate: the photo, or the video's first frame. */
  public MealImage first() {
    return images.getFirst();
  }

  /** All photos' bytes together, for the log of a refused request. */
  public int totalBytes() {
    return images.stream().mapToInt(image -> image.bytes().length).sum();
  }
}
