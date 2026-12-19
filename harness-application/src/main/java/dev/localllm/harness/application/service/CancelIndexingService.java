package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.CancelIndexingCommand;
import dev.localllm.harness.application.port.in.CancelIndexingUseCase;

/**
 * Stops the indexing of a collection after the current document.
 */
public class CancelIndexingService implements CancelIndexingUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeIndexer indexer;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the collection
   * @param indexer runs the indexing
   */
  public CancelIndexingService(KnowledgeCatalog knowledgeCatalog, KnowledgeIndexer indexer) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.indexer = indexer;
  }

  @Override
  public boolean execute(CancelIndexingCommand command) {
    return indexer.cancel(
        knowledgeCatalog.resolve(command.name(), command.workingDirectory()).id());
  }
}
