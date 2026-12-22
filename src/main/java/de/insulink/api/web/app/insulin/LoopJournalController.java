package de.insulink.api.web.app.insulin;

import de.insulink.api.insulin.loop.LoopCycle;
import de.insulink.api.insulin.loop.LoopCycleRepository;
import de.insulink.api.insulin.loop.LoopStop;
import de.insulink.api.insulin.loop.LoopStopRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.security.Key;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The automation (loop) journal: every cycle the app's automation decided and
 * every time it switched itself off ({@link LoopJournalWire} has the shape).
 *
 * <p>Append only, like the basal sync: a cycle is a decision that has already
 * been made, so {@code sync} inserts the cycles and stops at times not stored
 * yet and never updates or deletes ({@link UnseenRows}). The app keeps about a
 * day of cycles; the account keeps them all. {@code find} returns everything,
 * oldest first, for the account archive.
 */
@RestController
public final class LoopJournalController extends AppRestController {
  /**
   * The most cycles taken from one request, above the app's batch of 100. A
   * longer body is truncated rather than rejected.
   */
  private static final int MAX_CYCLES = 300;
  private static final int MAX_STOPS = 100;

  private final LoopCycleRepository cycleRepository;
  private final LoopStopRepository stopRepository;

  private LoopJournalController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, LoopCycleRepository cycleRepository,
    LoopStopRepository stopRepository
  ) {
    super(authenticationKey, userRepository);
    this.cycleRepository = cycleRepository;
    this.stopRepository = stopRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/insulin/loop/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findJournal(HttpServletRequest request) {
    var userId = findUserId(request);
    var wire = LoopJournalWire.create(userId);
    return cycleRepository.findByUserIdOrderByCycleAt(userId)
      .thenCombine(stopRepository.findByUserIdOrderByStoppedAt(userId),
        (cycles, stops) -> journalResponse(wire, cycles, stops));
  }

  private ApiResponse journalResponse(
    LoopJournalWire wire, List<LoopCycle> cycles, List<LoopStop> stops
  ) {
    return ApiResponse.success(Map.of(
      "cycles", cycles.stream().map(wire::cycleInformation).toList(),
      "stops", stops.stream().map(wire::stopInformation).toList()));
  }

  @AppEndpoint
  @RequestMapping(path = "/insulin/loop/sync/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> syncJournal(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var body = ApiRequestBody.of(payload, response);
    var userId = findUserId(request);
    var wire = LoopJournalWire.create(userId);
    var cycles = body.getObjectList("cycles").stream()
      .limit(MAX_CYCLES).map(wire::cycle).toList();
    var stops = body.getObjectList("stops").stream()
      .limit(MAX_STOPS).map(wire::stop).toList();
    return cycleRows(userId).insert(cycles)
      .thenCombine(stopRows(userId).insert(stops), this::storedResponse);
  }

  private UnseenRows<LoopCycle> cycleRows(UUID userId) {
    return UnseenRows.create(
      times -> cycleRepository.findByUserIdAndCycleAtIn(userId, times),
      LoopCycle::cycleAt, cycleRepository::save);
  }

  private UnseenRows<LoopStop> stopRows(UUID userId) {
    return UnseenRows.create(
      times -> stopRepository.findByUserIdAndStoppedAtIn(userId, times),
      LoopStop::stoppedAt, stopRepository::save);
  }

  private ApiResponse storedResponse(int storedCycles, int storedStops) {
    return ApiResponse.success(Map.of(
      "stored_cycles", storedCycles, "stored_stops", storedStops));
  }
}
