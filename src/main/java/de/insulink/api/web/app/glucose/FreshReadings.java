package de.insulink.api.web.app.glucose;

import de.insulink.api.glucose.GlucoseEntry;
import de.insulink.api.web.request.ApiRequestBody;
import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.util.List;

/**
 * The readings a forecast request brings along: the client's freshest ones,
 * which its debounced sync may not have stored yet. The sidecar takes them as
 * given, so only what can be such a reading is forwarded: the newest
 * {@link #MAXIMUM}, none older than {@link #WINDOW} and none dated further
 * ahead than {@link #CLOCK_AHEAD}.
 */
@RequiredArgsConstructor(staticName = "create")
final class FreshReadings {
  /** A day of five-minute readings is 288; the app sends a handful. */
  private static final int MAXIMUM = 300;
  private static final Duration WINDOW = Duration.ofDays(14);
  /** How far a phone's clock may run ahead of the server's. */
  static final Duration CLOCK_AHEAD = Duration.ofMinutes(5);

  private final ApiRequestBody body;
  private final long now;

  /**
   * Each {@code {"value", "time"}} pair of the body's {@code readings} array.
   * Absent is valid: an empty list lets the predictor anchor to the DB tip.
   */
  List<GlucoseEntry> entries() {
    if (!body.has("readings")) {
      return List.of();
    }
    var readings = body.getObjectList("readings").stream()
      .map(reading -> GlucoseEntry.create(
        null, null, reading.getFloat("value"), reading.getLong("time")))
      .filter(reading -> reading.recordedAt() >= now - WINDOW.toMillis())
      .filter(reading -> reading.recordedAt() <= now + CLOCK_AHEAD.toMillis())
      .toList();
    return readings.subList(Math.max(0, readings.size() - MAXIMUM), readings.size());
  }
}
