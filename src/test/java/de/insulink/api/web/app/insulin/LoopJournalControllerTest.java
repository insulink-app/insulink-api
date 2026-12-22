package de.insulink.api.web.app.insulin;

import de.insulink.api.insulin.loop.LoopCycle;
import de.insulink.api.insulin.loop.LoopCycleRepository;
import de.insulink.api.insulin.loop.LoopStop;
import de.insulink.api.insulin.loop.LoopStopRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * The automation journal is append only: an unseen cycle is stored with every
 * field as its own column, a cycle already stored is skipped so a repeated push
 * writes nothing, and the archive reads it back in the shape the app pushes.
 */
@AppControllerTest(LoopJournalController.class)
final class LoopJournalControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final String FULL_CYCLE = "{\"at\":1700000000000,\"rate\":1.4,"
    + "\"schedule\":0.8,\"reason\":\"correcting\",\"sent\":true,\"bound\":\"maxIob\","
    + "\"mgdl\":182,\"trend\":1.5,\"iob\":2.25,\"smb\":0.3,"
    + "\"smb_bound\":\"maxMicroBolus\",\"activity\":\"sport\"}";
  private static final String BARE_CYCLE = "{\"at\":1700000300000,\"rate\":0,"
    + "\"schedule\":0.8,\"reason\":\"noGlucose\",\"sent\":false,\"iob\":0}";

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private LoopCycleRepository cycleRepository;
  @MockitoBean
  private LoopStopRepository stopRepository;

  @BeforeEach
  void stubRepositories() {
    Mockito.when(cycleRepository.findByUserIdAndCycleAtIn(Mockito.any(), Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(stopRepository.findByUserIdAndStoppedAtIn(Mockito.any(), Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(cycleRepository.save(Mockito.any())).thenAnswer(invocation ->
      CompletableFuture.completedFuture(invocation.getArgument(0)));
    Mockito.when(stopRepository.save(Mockito.any())).thenAnswer(invocation ->
      CompletableFuture.completedFuture(invocation.getArgument(0)));
  }

  private ResultActions sync(String cycles, String stops) throws Exception {
    return AsyncEndpoint.on(mockMvc).call(post("/insulin/loop/sync/")
      .header("Authorization", TestAuthentication.bearer(USER_ID))
      .contentType(MediaType.APPLICATION_JSON)
      .content("{\"cycles\":" + cycles + ",\"stops\":" + stops + "}"));
  }

  private List<LoopCycle> savedCycles() {
    var saved = ArgumentCaptor.forClass(LoopCycle.class);
    Mockito.verify(cycleRepository, Mockito.atLeast(0)).save(saved.capture());
    return saved.getAllValues();
  }

  @Test
  void everyFieldOfACycleIsStoredAgainstTheCaller() throws Exception {
    sync("[" + FULL_CYCLE + "]", "[]").andExpect(jsonPath("$.stored_cycles").value(1));

    var cycle = savedCycles().getFirst();
    assertEquals(USER_ID, cycle.userId());
    assertEquals(1700000000000L, cycle.cycleAt());
    assertEquals(1.4, cycle.unitsPerHour());
    assertEquals("maxIob", cycle.boundBy());
    assertEquals(182, cycle.mgdl());
    assertEquals(0.3, cycle.microBolusUnits());
    assertEquals("maxMicroBolus", cycle.microBolusBoundBy());
    assertEquals("sport", cycle.activity());
  }

  @Test
  void keysTheAppLeavesOutAreStoredAsTheirDefaults() throws Exception {
    sync("[" + BARE_CYCLE + "]", "[]").andExpect(jsonPath("$.stored_cycles").value(1));

    var cycle = savedCycles().getFirst();
    assertNull(cycle.mgdl());
    assertNull(cycle.boundBy());
    assertEquals(0, cycle.microBolusUnits());
    assertEquals("normal", cycle.activity());
  }

  @Test
  void aCycleAlreadyStoredIsNotWrittenAgain() throws Exception {
    Mockito.when(cycleRepository.findByUserIdAndCycleAtIn(Mockito.any(), Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(List.of(LoopCycle.create(
        UUID.randomUUID(), USER_ID, 1700000000000L, 1.4, 0.8, "correcting", true,
        null, 182, null, 2.25, 0, null, "normal"))));
    sync("[" + FULL_CYCLE + "," + BARE_CYCLE + "]", "[]")
      .andExpect(jsonPath("$.stored_cycles").value(1));

    assertEquals(List.of(1700000300000L),
      savedCycles().stream().map(LoopCycle::cycleAt).toList());
  }

  @Test
  void aStopIsStoredWithItsCause() throws Exception {
    sync("[]", "[{\"at\":1700000600000,\"cause\":\"podUnreachable\"}]")
      .andExpect(jsonPath("$.stored_stops").value(1));

    var saved = ArgumentCaptor.forClass(LoopStop.class);
    Mockito.verify(stopRepository).save(saved.capture());
    assertEquals("podUnreachable", saved.getValue().cause());
    assertEquals(1700000600000L, saved.getValue().stoppedAt());
  }

  @Test
  void findReturnsTheJournalInTheSyncShape() throws Exception {
    Mockito.when(cycleRepository.findByUserIdOrderByCycleAt(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(LoopCycle.create(
        UUID.randomUUID(), USER_ID, 1700000000000L, 1.4, 0.8, "correcting", true,
        null, 182, null, 2.25, 0, null, "normal"))));
    Mockito.when(stopRepository.findByUserIdOrderByStoppedAt(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    AsyncEndpoint.on(mockMvc).call(get("/insulin/loop/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(jsonPath("$.cycles[0].at").value(1700000000000L))
      .andExpect(jsonPath("$.cycles[0].rate").value(1.4))
      .andExpect(jsonPath("$.cycles[0].mgdl").value(182))
      .andExpect(jsonPath("$.cycles[0].sent").value(true))
      .andExpect(jsonPath("$.cycles[0].bound").doesNotExist())
      .andExpect(jsonPath("$.stops").isEmpty());
  }
}
