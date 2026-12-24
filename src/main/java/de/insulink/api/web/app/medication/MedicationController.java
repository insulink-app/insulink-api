package de.insulink.api.web.app.medication;

import de.insulink.api.database.UserCollection;
import de.insulink.api.medication.Medication;
import de.insulink.api.medication.MedicationIntake;
import de.insulink.api.medication.MedicationIntakeRepository;
import de.insulink.api.medication.MedicationRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.request.ApiRequestBody;
import de.insulink.api.web.response.ApiResponse;
import de.insulink.api.web.security.app.AppEndpoint;
import de.insulink.api.web.security.app.AppRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.JSONArray;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Key;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/**
 * The user's medications and what was taken of them. {@code find} returns the
 * plan and the intake log; {@code sync} replaces both with the app's complete
 * current copy (the app owns writes). See {@code docs/MEDICATION.md}.
 *
 * <p>{@code ponytail:} every push carries the whole intake log, a row per noted
 * dose. Replace only the days a push covers, like the drinks, once that is slow.
 */
@RestController
public final class MedicationController extends AppRestController {
  private static final int MAXIMUM_MEDICATIONS = 200;
  private static final int MAXIMUM_PHASES = 500;
  private static final int MAXIMUM_INTAKES = 50_000;
  private static final int MAXIMUM_TEXT = 200;

  private final MedicationRepository medicationRepository;
  private final MedicationIntakeRepository medicationIntakeRepository;

  private MedicationController(
    @Qualifier("authenticationKey") Key authenticationKey,
    UserRepository userRepository, MedicationRepository medicationRepository,
    MedicationIntakeRepository medicationIntakeRepository
  ) {
    super(authenticationKey, userRepository);
    this.medicationRepository = medicationRepository;
    this.medicationIntakeRepository = medicationIntakeRepository;
  }

  @AppEndpoint
  @RequestMapping(path = "/medication/find/", method = RequestMethod.GET)
  public CompletableFuture<ApiResponse> findMedications(HttpServletRequest request) {
    var userId = findUserId(request);
    return medicationRepository.findByUserIdOrderByOrderIndex(userId)
      .thenCompose(medications -> medicationIntakeRepository
        .findByUserIdOrderByDoseDayAscDoseMinuteAsc(userId)
        .thenApply(intakes -> ApiResponse.success(Map.of(
          "medications", medications.stream().map(this::information).toList(),
          "intakes", intakes.stream().map(this::information).toList()))));
  }

  /**
   * A push that lacks a field is refused whole before anything is deleted:
   * stored with the defaults, it would replace the account's copy with an
   * emptied one.
   */
  @AppEndpoint
  @RequestMapping(path = "/medication/sync/", method = RequestMethod.POST)
  public CompletableFuture<ApiResponse> syncMedications(
    HttpServletRequest request, @RequestBody String payload,
    HttpServletResponse response
  ) {
    var userId = findUserId(request);
    var body = ApiRequestBody.of(payload, response);
    var pushed = body.getObjectList("medications", MAXIMUM_MEDICATIONS);
    var medications = IntStream.range(0, pushed.size())
      .mapToObj(index -> medication(userId, pushed.get(index), index)).toList();
    var intakes = body.getObjectList("intakes", MAXIMUM_INTAKES).stream()
      .map(entry -> intake(userId, entry)).toList();
    if (response.getStatus() == HttpServletResponse.SC_BAD_REQUEST) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    return UserCollection.create(medicationRepository).replace(userId, medications)
      .thenCompose(_ -> UserCollection.create(medicationIntakeRepository)
        .replace(userId, intakes));
  }

  private Medication medication(UUID userId, ApiRequestBody entry, int orderIndex) {
    return Medication.create(UUID.randomUUID(), userId,
      entry.getString("id", MAXIMUM_TEXT),
      entry.getSanitizedString("name", MAXIMUM_TEXT), phases(entry),
      entry.getLong("added_at"), entry.getBoolean("remind"),
      entry.has("stopped_at") ? entry.getLong("stopped_at") : null, orderIndex);
  }

  /** The phases with every field read as its type, so a pull can rely on them. */
  private String phases(ApiRequestBody entry) {
    var phases = new JSONArray();
    for (var phase : entry.getObjectList("phases", MAXIMUM_PHASES)) {
      phases.put(Map.of(
        "from", day(phase, "from"),
        "dose", phase.getSanitizedString("dose", MAXIMUM_TEXT),
        "minutes", phase.<Number>getList("minutes").stream()
          .map(Number::intValue).toList()));
    }
    return phases.toString();
  }

  private MedicationIntake intake(UUID userId, ApiRequestBody entry) {
    return MedicationIntake.create(UUID.randomUUID(), userId,
      entry.getString("medication_id", MAXIMUM_TEXT), day(entry, "day"),
      entry.getInt("minute"), entry.getLong("at"), entry.getBoolean("skipped"));
  }

  /** A calendar day as {@code yyyy-MM-dd}; anything else refuses the push. */
  private String day(ApiRequestBody entry, String key) {
    try {
      return LocalDate.parse(entry.getString(key)).toString();
    } catch (DateTimeParseException _) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
  }

  private Map<String, Object> information(Medication medication) {
    var info = new HashMap<String, Object>();
    info.put("id", medication.medicationId());
    info.put("name", medication.name());
    info.put("phases", new JSONArray(medication.phases()).toList());
    info.put("added_at", medication.addedAt());
    info.put("remind", medication.remind());
    if (medication.stoppedAt() != null) {
      info.put("stopped_at", medication.stoppedAt());
    }
    return info;
  }

  private Map<String, Object> information(MedicationIntake intake) {
    return Map.of("medication_id", intake.medicationId(), "day", intake.doseDay(),
      "minute", intake.doseMinute(), "at", intake.notedAt(),
      "skipped", intake.skipped());
  }
}
