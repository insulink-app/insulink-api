package de.insulink.api.nutrition.check;

import de.insulink.api.database.DatabaseRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Repository
public interface ProductCheckRepository extends DatabaseRepository<ProductCheck, String> {
  @Async
  CompletableFuture<List<ProductCheck>> findByCheckKeyIn(Collection<String> checkKeys);
}
