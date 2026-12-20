package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.port.in.DeleteCollectionUseCase;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Deletes a collection with its index.
 */
public class DeleteCollectionService implements DeleteCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final KnowledgeCatalogPort catalogPort;
  private final VectorIndexPort vectorIndexPort;
  private final KnowledgeIndexer indexer;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the collection
   * @param catalogPort removes the manifest
   * @param vectorIndexPort removes the index
   * @param indexer refuses a collection being indexed
   * @param mapper builds the result
   */
  public DeleteCollectionService(KnowledgeCatalog knowledgeCatalog,
      KnowledgeCatalogPort catalogPort, VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.catalogPort = catalogPort;
    this.vectorIndexPort = vectorIndexPort;
    this.indexer = indexer;
    this.mapper = mapper;
  }

  @Override
  public KnowledgeCollectionResult execute(DeleteCollectionCommand command) {
    KnowledgeCollection collection =
        knowledgeCatalog.resolve(command.name(), command.workingDirectory());
    indexer.requireIdle(collection);
    catalogPort.delete(collection.id());
    vectorIndexPort.drop(collection.id());
    return mapper.toCollectionResult(collection, 0, 0, false);
  }
}
