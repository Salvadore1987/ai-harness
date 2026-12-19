package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.service.KnowledgeCatalog;

/**
 * Knowledge collections kept in insertion order.
 */
public final class InMemoryKnowledgeCatalogPort implements KnowledgeCatalogPort {

  private final Map<KnowledgeCollectionId, KnowledgeCollection> collections =
      new LinkedHashMap<>();

  /**
   * Adds a global collection made with {@link FakeEmbeddingPort#PROFILE}.
   *
   * @param name collection name
   * @param enabled whether searches use it
   * @return its id
   */
  public KnowledgeCollectionId global(String name, boolean enabled) {
    KnowledgeCollectionId id = KnowledgeCollectionId.newId();
    save(new KnowledgeCollection(id, name, KnowledgeScope.GLOBAL, null, List.of(),
        FakeEmbeddingPort.PROFILE, ChunkingPolicy.DEFAULT, enabled));
    return id;
  }

  /**
   * A catalog over this port that treats every directory but the chats one as a project.
   *
   * @return the catalog
   */
  public KnowledgeCatalog catalog() {
    return new KnowledgeCatalog(this, new FakeProjectDirectoryPort());
  }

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
