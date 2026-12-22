package de.insulink.api.web.app.insulin;

import de.insulink.api.insulin.loop.LoopCycle;
import de.insulink.api.insulin.loop.LoopStop;
import de.insulink.api.web.request.ApiRequestBody;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The wire form of the automation journal, which is the app's own storage form
 * of a cycle ({@code PodLoopCycle.toJson}): {@code at, rate, schedule, reason,
 * sent, bound?, mgdl?, trend?, iob, smb?, smb_bound?, activity?}. The app leaves
 * a key out when it holds nothing, so an absent {@code smb} is no micro bolus
 * and an absent {@code activity} is the normal mode. A stop is
 * {@code {at, cause}}. Read back in the same shape, so a restore can post it.
 */
@RequiredArgsConstructor(staticName = "create")
final class LoopJournalWire {
  private static final int MAX_SLUG_LENGTH = 32;
  private static final String NORMAL_ACTIVITY = "normal";

  private final UUID userId;

  LoopCycle cycle(ApiRequestBody entry) {
    return LoopCycle.create(UUID.randomUUID(), userId, entry.getLong("at"),
      entry.getDouble("rate"), entry.getDouble("schedule"),
      entry.getString("reason", MAX_SLUG_LENGTH), entry.getBoolean("sent"),
      optionalSlug(entry, "bound"), optionalInteger(entry, "mgdl"),
      optionalDouble(entry, "trend"), entry.getDouble("iob"),
      entry.has("smb") ? entry.getDouble("smb") : 0,
      optionalSlug(entry, "smb_bound"),
      entry.has("activity") ? entry.getString("activity", MAX_SLUG_LENGTH) : NORMAL_ACTIVITY);
  }

  LoopStop stop(ApiRequestBody entry) {
    return LoopStop.create(UUID.randomUUID(), userId, entry.getLong("at"),
      entry.getString("cause", MAX_SLUG_LENGTH));
  }

  Map<String, Object> cycleInformation(LoopCycle cycle) {
    var information = new HashMap<String, Object>(Map.of("at", cycle.cycleAt(),
      "rate", cycle.unitsPerHour(), "schedule", cycle.scheduledUnitsPerHour(),
      "reason", cycle.reason(), "sent", cycle.delivered(), "iob", cycle.iobUnits(),
      "smb", cycle.microBolusUnits(), "activity", cycle.activity()));
    putPresent(information, "bound", cycle.boundBy());
    putPresent(information, "mgdl", cycle.mgdl());
    putPresent(information, "trend", cycle.trendPerMinute());
    putPresent(information, "smb_bound", cycle.microBolusBoundBy());
    return information;
  }

  Map<String, Object> stopInformation(LoopStop stop) {
    return Map.of("at", stop.stoppedAt(), "cause", stop.cause());
  }

  private String optionalSlug(ApiRequestBody entry, String key) {
    return entry.has(key) ? entry.getString(key, MAX_SLUG_LENGTH) : null;
  }

  private Integer optionalInteger(ApiRequestBody entry, String key) {
    return entry.has(key) ? Integer.valueOf(entry.getInt(key)) : null;
  }

  private Double optionalDouble(ApiRequestBody entry, String key) {
    return entry.has(key) ? Double.valueOf(entry.getDouble(key)) : null;
  }

  private void putPresent(Map<String, Object> information, String key, Object value) {
    if (value != null) {
      information.put(key, value);
    }
  }
}
