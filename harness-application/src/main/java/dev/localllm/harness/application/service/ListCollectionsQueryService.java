package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListCollectionsCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.port.in.ListCollectionsQuery;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Lists the knowledge collections a session sees, or all of them.
 */
public class ListCollectionsQueryService implements ListCollectionsQuery {

  private final KnowledgeCatalog knowledgeCatalog;
  private final VectorIndexPort vectorIndexPort;
  private final KnowledgeIndexer indexer;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog tells the visible collections
   * @param vectorIndexPort counts the indexed documents and their size
   * @param indexer tells the collections being indexed
   * @param mapper builds the results
   */
  public ListCollectionsQueryService(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer,
      KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.vectorIndexPort = vectorIndexPort;
    this.indexer = indexer;
    this.mapper = mapper;
  }

  @Override
  public List<KnowledgeCollectionResult> execute(ListCollectionsCriteria criteria) {
    return knowledgeCatalog.visible(criteria.workingDirectory()).stream()
        .map(collection -> mapper.toCollectionResult(collection,
            vectorIndexPort.documents(collection.id()).size(),
            vectorIndexPort.sizeBytes(collection.id()),
            indexer.isIndexing(collection.id())))
        .toList();
  }
}
