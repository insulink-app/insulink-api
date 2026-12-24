package de.insulink.api.web.app.medication;

import de.insulink.api.medication.Medication;
import de.insulink.api.medication.MedicationIntake;
import de.insulink.api.medication.MedicationIntakeRepository;
import de.insulink.api.medication.MedicationRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The medication endpoints as the app sees them: {@code find} hands the plan
 * back in the shape it was pushed in, {@code sync} replaces plan and intake
 * log, and a push that cannot be read whole deletes nothing.
 */
@AppControllerTest(MedicationController.class)
final class MedicationControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final String PUSH = """
    {"medications": [
      {"id": "first", "name": "Example", "added_at": 1700000000000,
       "remind": true, "stopped_at": 1700000500000,
       "phases": [{"from": "2026-12-23", "dose": "1 tablet", "minutes": [480, 1200]}]},
      {"id": "second", "name": "Other", "added_at": 1700000000001,
       "remind": false, "phases": []}],
     "intakes": [{"medication_id": "first", "day": "2026-12-23", "minute": 480,
       "at": 1700000100000, "skipped": false}]}""";

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private MedicationRepository medicationRepository;
  @MockitoBean
  private MedicationIntakeRepository medicationIntakeRepository;

  private AsyncEndpoint endpoint;

  @BeforeEach
  void stubEmptyAccount() {
    endpoint = AsyncEndpoint.on(mockMvc);
    Mockito.when(medicationRepository.findByUserIdOrderByOrderIndex(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(medicationIntakeRepository
        .findByUserIdOrderByDoseDayAscDoseMinuteAsc(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(medicationRepository.deleteAllOfUser(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(medicationIntakeRepository.deleteAllOfUser(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(medicationRepository.save(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(null));
    Mockito.when(medicationIntakeRepository.save(Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(null));
  }

  private ResultActions sync(String payload) throws Exception {
    return mockMvc.perform(post("/medication/sync/")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON).content(payload));
  }

  @Test
  void findReturnsThePlanAndTheLogInTheShapeTheAppPushes() throws Exception {
    Mockito.when(medicationRepository.findByUserIdOrderByOrderIndex(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(Medication.create(
        UUID.randomUUID(), USER_ID, "first", "Example",
        "[{\"from\":\"2026-12-23\",\"dose\":\"1 tablet\",\"minutes\":[480]}]",
        1_700_000_000_000L, true, null, 0))));
    Mockito.when(medicationIntakeRepository
        .findByUserIdOrderByDoseDayAscDoseMinuteAsc(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(MedicationIntake.create(
        UUID.randomUUID(), USER_ID, "first", "2026-12-23", 480,
        1_700_000_100_000L, true))));
    endpoint.call(get("/medication/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.medications[0].id").value("first"))
      .andExpect(jsonPath("$.medications[0].phases[0].from").value("2026-12-23"))
      .andExpect(jsonPath("$.medications[0].phases[0].minutes[0]").value(480))
      .andExpect(jsonPath("$.medications[0].stopped_at").doesNotExist())
      .andExpect(jsonPath("$.intakes[0].medication_id").value("first"))
      .andExpect(jsonPath("$.intakes[0].day").value("2026-12-23"))
      .andExpect(jsonPath("$.intakes[0].minute").value(480))
      .andExpect(jsonPath("$.intakes[0].skipped").value(true));
  }

  @Test
  void syncReplacesThePlanAndTheLogWithWhatWasPushed() throws Exception {
    endpoint.call(post("/medication/sync/")
        .header("Authorization", TestAuthentication.bearer(USER_ID))
        .contentType(MediaType.APPLICATION_JSON).content(PUSH))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.success").value(true));
    var medications = ArgumentCaptor.forClass(Medication.class);
    var intake = ArgumentCaptor.forClass(MedicationIntake.class);
    Mockito.verify(medicationRepository).deleteAllOfUser(USER_ID);
    Mockito.verify(medicationIntakeRepository).deleteAllOfUser(USER_ID);
    Mockito.verify(medicationRepository, Mockito.times(2)).save(medications.capture());
    Mockito.verify(medicationIntakeRepository).save(intake.capture());
    var first = medications.getAllValues().getFirst();
    Assertions.assertEquals(USER_ID, first.userId());
    Assertions.assertEquals("first", first.medicationId());
    Assertions.assertEquals(1_700_000_500_000L, first.stoppedAt());
    Assertions.assertTrue(first.phases().contains("\"minutes\":[480,1200]"));
    Assertions.assertNull(medications.getAllValues().getLast().stoppedAt());
    Assertions.assertEquals(1, medications.getAllValues().getLast().orderIndex());
    Assertions.assertEquals("2026-12-23", intake.getValue().doseDay());
    Assertions.assertEquals(480, intake.getValue().doseMinute());
    Assertions.assertEquals(1_700_000_100_000L, intake.getValue().notedAt());
  }

  /** Stored with defaults, a half-read push would empty the account's copy. */
  @Test
  void aPushLackingAFieldIsRefusedAndDeletesNothing() throws Exception {
    sync("{\"medications\": []}").andExpect(status().isBadRequest());
    sync(PUSH.replace("\"remind\": true,", "")).andExpect(status().isBadRequest());
    sync(PUSH.replace("\"day\": \"2026-12-23\"", "\"day\": \"yesterday\""))
      .andExpect(status().isBadRequest());
    Mockito.verify(medicationRepository, Mockito.never()).deleteAllOfUser(USER_ID);
    Mockito.verify(medicationIntakeRepository, Mockito.never()).deleteAllOfUser(USER_ID);
  }
}
