package de.insulink.api.web.app.nutrition;

import de.insulink.api.insulin.delivery.PumpDeliveryRepository;
import de.insulink.api.nutrition.Meal;
import de.insulink.api.nutrition.MealRepository;
import de.insulink.api.user.UserRepository;
import de.insulink.api.web.AppControllerTest;
import de.insulink.api.web.AsyncEndpoint;
import de.insulink.api.web.TestAuthentication;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * A meal sync that carries exact copies of one meal, as every app does whose
 * log was doubled by an earlier overlapping sync. The copies are dropped, a
 * meal that differs in any value is not. And the app holds only its newest
 * meals, so a sync replaces only the span its list covers.
 */
@AppControllerTest(MealController.class)
final class MealSyncTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final String LUNCH = "{\"time\": 1795950000000, \"carbs\": 60.0,"
    + " \"glucose\": 140, \"bolus\": 4.5, \"entries\": [{\"name\": \"Rice\","
    + " \"amount\": 150.0, \"carbs\": 60.0}]}";
  private static final String LUNCH_WITHOUT_BOLUS = LUNCH.replace("4.5", "0.0");

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private MealRepository mealRepository;
  @MockitoBean
  private PumpDeliveryRepository deliveryRepository;

  private final List<Meal> stored = new CopyOnWriteArrayList<>();

  @BeforeEach
  void stubRepository() {
    Mockito.when(mealRepository.deleteOfUserSince(Mockito.eq(USER_ID), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(mealRepository.deleteOfUserAtTimes(Mockito.eq(USER_ID), Mockito.any()))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(deliveryRepository.findByUserIdOrderByDeliveredAt(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(mealRepository.save(Mockito.any()))
      .thenAnswer(invocation -> store(invocation.getArgument(0)));
  }

  private CompletableFuture<Meal> store(Meal meal) {
    stored.add(meal);
    return CompletableFuture.completedFuture(meal);
  }

  private void sync(String... meals) throws Exception {
    post("{\"meals\": [" + String.join(",", meals) + "]}");
  }

  private void post(String body) throws Exception {
    AsyncEndpoint.on(mockMvc).call(MockMvcRequestBuilders.post("/nutrition/meals/sync/")
        .header("Authorization", TestAuthentication.bearer(USER_ID))
        .contentType(MediaType.APPLICATION_JSON).content(body))
      .andExpect(jsonPath("$.success").value(true));
  }

  @Test
  void aPushNamingItsDeletionsReplacesOnlyTheNamedMeals() throws Exception {
    post("{\"meals\": [" + LUNCH + "], \"removed\": [1795940000000]}");
    Mockito.verify(mealRepository).deleteOfUserAtTimes(USER_ID,
      Set.of(1795950000000L, 1795940000000L));
    Mockito.verify(mealRepository, Mockito.never())
      .deleteOfUserSince(Mockito.any(), Mockito.anyLong());
  }

  @Test
  void deletingTheLastMealReachesTheAccount() throws Exception {
    post("{\"meals\": [], \"removed\": [1795950000000]}");
    Mockito.verify(mealRepository).deleteOfUserAtTimes(USER_ID, Set.of(1795950000000L));
  }

  @Test
  void exactCopiesOfAMealAreStoredOnce() throws Exception {
    sync(LUNCH, LUNCH, LUNCH);
    Assertions.assertEquals(1, stored.size());
  }

  @Test
  void aMealThatDiffersInAValueIsKept() throws Exception {
    sync(LUNCH, LUNCH_WITHOUT_BOLUS);
    Assertions.assertEquals(2, stored.size());
  }

  @Test
  void onlyTheSpanThePushCoversIsReplaced() throws Exception {
    sync(LUNCH.replace("1795950000000", "1795990000000"), LUNCH);
    Mockito.verify(mealRepository).deleteOfUserSince(USER_ID, 1795950000000L);
    Mockito.verify(mealRepository, Mockito.never()).deleteAllOfUser(Mockito.any());
  }

  @Test
  void findReadsADoubledLogBackClean() throws Exception {
    var copy = Meal.create(UUID.randomUUID(), USER_ID, 1795950000000L, 60, 140, 4.5,
      "[]", true, null);
    Mockito.when(mealRepository.findByUserIdOrderByTime(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(copy, copy, copy)));
    AsyncEndpoint.on(mockMvc).call(get("/nutrition/meals/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(jsonPath("$.meals.length()").value(1));
  }

  @Test
  void anEmptyPushDeletesNothing() throws Exception {
    sync();
    Mockito.verify(mealRepository).deleteOfUserSince(USER_ID, Long.MAX_VALUE);
  }
}
