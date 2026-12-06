package de.insulink.api.nutrition.check;

import de.insulink.api.claude.ClaudeRunnerClient;
import de.insulink.api.nutrition.Product;
import de.insulink.api.nutrition.ProductRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** A product is looked up after the estimate and its answer kept by barcode. */
final class ProductCheckerTest {
  private static final String RESULT = """
    {"type":"result","is_error":false,"structured_output":{"found":true,"carbs":58,"fat":30,"protein":8,"kcal":530}}
    """;

  @Test
  void keepsWhatTheSearchFound() throws Exception {
    var runner = Mockito.mock(ClaudeRunnerClient.class);
    var repository = Mockito.mock(ProductCheckRepository.class);
    Mockito.when(runner.complete(Mockito.any())).thenReturn(RESULT);
    Mockito.when(repository.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));
    var products = Mockito.mock(ProductRepository.class);
    var product = Product.create(UUID.randomUUID(), UUID.randomUUID(), "4008400",
      "Country", "Kinder", "g", 23.5, "bar", 54.0, 31.0, 9.0, 560.0, 0);
    Mockito.when(products.findByBarcode("4008400"))
      .thenReturn(CompletableFuture.completedFuture(List.of(product)));
    Mockito.when(products.save(Mockito.any()))
      .thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));

    ProductChecker.create(runner, repository, products).checkLater(List.of(product));

    var saved = ArgumentCaptor.forClass(ProductCheck.class);
    Mockito.verify(repository, Mockito.timeout(2000)).save(saved.capture());
    Assertions.assertEquals("4008400", saved.getValue().barcode());
    Assertions.assertTrue(saved.getValue().found());
    Assertions.assertEquals(58.0, saved.getValue().carbs());
    var updated = ArgumentCaptor.forClass(Product.class);
    Mockito.verify(products, Mockito.timeout(2000)).save(updated.capture());
    Assertions.assertEquals(product.id(), updated.getValue().id());
    Assertions.assertEquals(58.0, updated.getValue().carbs());
  }

  @Test
  void asksAboutTheProductAsQuotedData() {
    var product = Product.create(UUID.randomUUID(), UUID.randomUUID(), "1", "Bar",
      "Brand", "g", null, "", 1, 1, 1, 1, 0);
    var request = ProductCheckPrompt.create(product).request();
    Assertions.assertTrue(request.getBoolean("web_search"));
    Assertions.assertTrue(request.toString().contains("\\\"barcode\\\":\\\"1\\\""));
  }
}
