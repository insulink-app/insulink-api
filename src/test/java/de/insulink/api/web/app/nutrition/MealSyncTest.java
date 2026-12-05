package de.insulink.api.web.app.nutrition;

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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * A meal sync that carries exact copies of one meal, as every app does whose
 * log was doubled by an earlier overlapping sync. The copies are dropped, a
 * meal that differs in any value is not.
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

  private final List<Meal> stored = new CopyOnWriteArrayList<>();

  @BeforeEach
  void stubRepository() {
    Mockito.when(mealRepository.deleteAllOfUser(USER_ID))
      .thenReturn(CompletableFuture.completedFuture(0));
    Mockito.when(mealRepository.save(Mockito.any()))
      .thenAnswer(invocation -> store(invocation.getArgument(0)));
  }

  private CompletableFuture<Meal> store(Meal meal) {
    stored.add(meal);
    return CompletableFuture.completedFuture(meal);
  }

  private void sync(String... meals) throws Exception {
    AsyncEndpoint.on(mockMvc).call(post("/nutrition/meals/sync/")
        .header("Authorization", TestAuthentication.bearer(USER_ID))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"meals\": [" + String.join(",", meals) + "]}"))
      .andExpect(jsonPath("$.success").value(true));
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
}
