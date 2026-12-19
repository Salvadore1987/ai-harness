package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;

/**
 * Knowledge collections kept in insertion order.
 */
public final class InMemoryKnowledgeCatalogPort implements KnowledgeCatalogPort {

  private final Map<KnowledgeCollectionId, KnowledgeCollection> collections =
      new LinkedHashMap<>();

  @Override
  public synchronized List<KnowledgeCollection> findAll() {
    return new ArrayList<>(collections.values());
  }

  @Override
  public synchronized void save(KnowledgeCollection collection) {
    collections.put(collection.id(), collection);
  }

  @Override
  public synchronized void delete(KnowledgeCollectionId id) {
    collections.remove(id);
  }
}
