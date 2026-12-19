package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.port.in.IndexCollectionUseCase;

/**
 * Indexes the new and changed documents of a collection the session sees.
 */
public class IndexCollectionService implements IndexCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeIndexer indexer;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the collection
   * @param indexer indexes it
   */
  public IndexCollectionService(KnowledgeCatalog knowledgeCatalog, KnowledgeIndexer indexer) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.indexer = indexer;
  }

  @Override
  public IndexingResult execute(IndexCollectionCommand command) {
    return indexer.index(knowledgeCatalog.resolve(command.name(), command.workingDirectory()));
  }
}
