package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;

/**
 * Manifests of the knowledge collections.
 */
public interface KnowledgeCatalogPort {

  /**
   * Reads every collection.
   *
   * @return collections in the order they were created
   */
  List<KnowledgeCollection> findAll();

  /**
   * Stores a new collection or replaces one with the same id.
   *
   * @param collection collection to store
   */
  void save(KnowledgeCollection collection);

  /**
   * Removes a collection manifest; an unknown id is ignored.
   *
   * @param id collection to remove
   */
  void delete(KnowledgeCollectionId id);
}
