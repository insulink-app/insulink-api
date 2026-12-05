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
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The meal log, replace-all like the rest of the nutrition collections. The
 * per-meal food list is stored as the JSON array the app sent and handed back
 * as an array again, not as the string it is stored in.
 */
@AppControllerTest(MealController.class)
final class MealControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();

  @Autowired
  private MockMvc mockMvc;
  @MockitoBean
  private UserRepository userRepository;
  @MockitoBean
  private MealRepository mealRepository;
  @MockitoBean
  private PumpDeliveryRepository deliveryRepository;

  private AsyncEndpoint endpoint;

  @BeforeEach
  void stubEmptyLog() {
    endpoint = AsyncEndpoint.on(mockMvc);
    Mockito.when(mealRepository.findByUserIdOrderByTime(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
    Mockito.when(mealRepository.save(Mockito.any()))
      .thenAnswer(invocation -> CompletableFuture
        .completedFuture(invocation.getArgument(0)));
    Mockito.when(mealRepository.deleteOfUserSince(Mockito.any(), Mockito.anyLong()))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(deliveryRepository.findByUserIdOrderByDeliveredAt(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of()));
  }

  private void sync(String payload) throws Exception {
    endpoint.call(post("/nutrition/meals/sync/")
        .header("Authorization", TestAuthentication.bearer(USER_ID))
        .contentType(MediaType.APPLICATION_JSON)
        .content(payload))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.success").value(true));
  }

  @Test
  void findReturnsAnEmptyLogForANewUser() throws Exception {
    endpoint.call(get("/nutrition/meals/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.meals").isEmpty());
  }

  @Test
  void findRendersAMealWithItsFoodEntriesBackAsAnArray() throws Exception {
    Mockito.when(mealRepository.findByUserIdOrderByTime(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(Meal.create(
        UUID.randomUUID(), USER_ID, 1_700_000_000_000L, 62.5, 120, 6.0,
        "[{\"name\":\"Brot\",\"carbs\":30}]", false, null))));
    endpoint.call(get("/nutrition/meals/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(jsonPath("$.meals[0].time").value(1_700_000_000_000L))
      .andExpect(jsonPath("$.meals[0].carbs").value(62.5))
      .andExpect(jsonPath("$.meals[0].glucose").value(120))
      .andExpect(jsonPath("$.meals[0].bolus").value(6.0))
      .andExpect(jsonPath("$.meals[0].entries[0].name").value("Brot"))
      .andExpect(jsonPath("$.meals[0].entries[0].carbs").value(30))
      .andExpect(jsonPath("$.meals[0].delivered_by_pump").doesNotExist())
      .andExpect(jsonPath("$.meals[0].split_of").doesNotExist());
  }

  @Test
  void findHandsBackThePumpFlagAndTheSplitLink() throws Exception {
    Mockito.when(mealRepository.findByUserIdOrderByTime(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(List.of(Meal.create(
        UUID.randomUUID(), USER_ID, 1_700_000_900_000L, 0, 120, 0.5, "[]",
        true, 1_700_000_000_000L))));
    endpoint.call(get("/nutrition/meals/find/")
        .header("Authorization", TestAuthentication.bearer(USER_ID)))
      .andExpect(jsonPath("$.meals[0].delivered_by_pump").value(true))
      .andExpect(jsonPath("$.meals[0].split_of").value(1_700_000_000_000L));
  }

  @Test
  void syncStoresThePumpFlagAndTheSplitLink() throws Exception {
    sync("""
      {"meals": [
        {"time": 1700000900000, "carbs": 0, "glucose": 120, "bolus": 0.5,
         "entries": [], "delivered_by_pump": true, "split_of": 1700000000000}
      ]}""");
    var saved = ArgumentCaptor.forClass(Meal.class);
    Mockito.verify(mealRepository).save(saved.capture());
    Assertions.assertTrue(saved.getValue().deliveredByPump());
    Assertions.assertEquals(1_700_000_000_000L, saved.getValue().splitOf());
  }

  @Test
  void syncStoresThePushedMealsAgainstTheUser() throws Exception {
    sync("""
      {"meals": [
        {"time": 1700000000000, "carbs": 62.5, "glucose": 120, "bolus": 6.0,
         "entries": [{"name": "Brot", "carbs": 30}]}
      ]}""");
    var saved = ArgumentCaptor.forClass(Meal.class);
    Mockito.verify(mealRepository).save(saved.capture());
    var meal = saved.getValue();
    Assertions.assertEquals(USER_ID, meal.userId());
    Assertions.assertEquals(1_700_000_000_000L, meal.time());
    Assertions.assertEquals(62.5, meal.carbs());
    Assertions.assertEquals(120, meal.glucose());
    Assertions.assertEquals(6.0, meal.bolus());
    Assertions.assertTrue(meal.entries().contains("Brot"), meal.entries());
    Assertions.assertFalse(meal.deliveredByPump());
    Assertions.assertNull(meal.splitOf());
  }

  @Test
  void syncReplacesTheMealsFromItsOldestOn() throws Exception {
    sync("{\"meals\": [{\"time\": 1700000000000, \"carbs\": 10, \"glucose\": 120,"
      + " \"bolus\": 1, \"entries\": []}]}");
    Mockito.verify(mealRepository).deleteOfUserSince(USER_ID, 1_700_000_000_000L);
  }
}
