package de.insulink.api.nutrition.check;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.ProductRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A product is looked up after the estimate and its answer kept for its owner
 * alone: the search runs on text one user typed, so it must never write into
 * another account's products.
 */
final class ProductCheckerTest {
  private static final String BARCODE = "40084008";
  private static final String FOUND = """
    {"type":"result","is_error":false,"structured_output":{"found":true,"carbs":58,"fat":30,"protein":8,"kcal":530}}
    """;
  private static final String IMPLAUSIBLE = """
    {"type":"result","is_error":false,"structured_output":{"found":true,"carbs":900,"fat":0,"protein":0,"kcal":5}}
    """;

  private final ClaudeRunnerClient runner = Mockito.mock(ClaudeRunnerClient.class);
  private final ProductCheckRepository repository =
    Mockito.mock(ProductCheckRepository.class);
  private final ProductRepository products = Mockito.mock(ProductRepository.class);
  private final UUID ownerId = UUID.randomUUID();
  private final Product product = product(ownerId, BARCODE);

  private Product product(UUID userId, String barcode) {
    return Product.create(UUID.randomUUID(), userId, barcode, "Country",
      "Kinder", "g", 23.5, "bar", 54.0, 31.0, 9.0, 560.0, 0);
  }

  @BeforeEach
  void stubStorage() {
    Mockito.when(repository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    Mockito.when(products.findByUserIdAndBarcode(ownerId, BARCODE))
      .thenReturn(CompletableFuture.completedFuture(List.of(product)));
    Mockito.when(products.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
  }

  private ProductCheck savedCheck(String answer) throws Exception {
    Mockito.when(runner.complete(Mockito.any())).thenReturn(answer);
    ProductChecker.create(runner, repository, products).checkLater(List.of(product));
    var saved = ArgumentCaptor.forClass(ProductCheck.class);
    Mockito.verify(repository, Mockito.timeout(2000)).save(saved.capture());
    return saved.getValue();
  }

  @Test
  void keepsWhatTheSearchFound() throws Exception {
    var check = savedCheck(FOUND);
    Assertions.assertEquals(product.checkKey(), check.checkKey());
    Assertions.assertTrue(check.found());
    Assertions.assertEquals(58.0, check.carbs());
    var updated = ArgumentCaptor.forClass(Product.class);
    Mockito.verify(products, Mockito.timeout(2000)).save(updated.capture());
    Assertions.assertEquals(product.id(), updated.getValue().id());
    Assertions.assertEquals(58.0, updated.getValue().carbs());
  }

  @Test
  void theCheckIsKeyedByItsOwnerSoItNeverMatchesAnotherAccount() throws Exception {
    var check = savedCheck(FOUND);
    var sameBarcodeElsewhere = product(UUID.randomUUID(), BARCODE);
    Assertions.assertNotEquals(sameBarcodeElsewhere.checkKey(), check.checkKey());
  }

  @Test
  void onlyTheOwnersProductsAreLookedUpForTheUpdate() throws Exception {
    savedCheck(FOUND);
    Mockito.verify(products, Mockito.timeout(2000)).save(Mockito.any());
    Mockito.verify(products).findByUserIdAndBarcode(ownerId, BARCODE);
    Mockito.verifyNoMoreInteractions(products);
  }

  @Test
  void valuesNoRealProductHasCountAsNotFoundAndChangeNothing() throws Exception {
    Assertions.assertFalse(savedCheck(IMPLAUSIBLE).found());
    Mockito.verify(runner, Mockito.timeout(2000)).complete(Mockito.any());
    Mockito.verifyNoInteractions(products);
  }

  @Test
  void aProductWithoutARetailBarcodeIsNotLookedUp() {
    var handMade = List.of(product(ownerId, "1234567"),
      product(ownerId, "123456789012345"), product(ownerId, "4008400a"),
      product(ownerId, UUID.randomUUID().toString()));
    ProductChecker.create(runner, repository, products).checkLater(handMade);
    Mockito.verifyNoInteractions(runner, repository, products);
  }

  @Test
  void asksAboutTheProductAsQuotedData() {
    var request = ProductCheckPrompt.create(product).request();
    Assertions.assertTrue(request.getBoolean("web_search"));
    Assertions.assertTrue(request.toString()
      .contains("\\\"barcode\\\":\\\"" + BARCODE + "\\\""));
  }
}
