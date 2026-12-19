package dev.localllm.harness.application.service;

import java.util.Comparator;
import java.util.List;

import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.EmbeddingModelMismatchException;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Embeds the query once, searches every collection and merges the hits. The scores are
 * comparable because every collection must have been indexed with the active model.
 */
public class SearchKnowledgeQueryService implements SearchKnowledgeQuery {

  private static final int DEFAULT_LIMIT = 5;
  private static final int MAX_LIMIT = 20;

  private final KnowledgeCatalog knowledgeCatalog;
  private final VectorIndexPort vectorIndexPort;
  private final EmbeddingPort embeddingPort;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog tells the collections a session searches
   * @param vectorIndexPort finds the closest chunks of a collection
   * @param embeddingPort embeds the query
   * @param mapper builds the results
   */
  public SearchKnowledgeQueryService(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, EmbeddingPort embeddingPort,
      KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.vectorIndexPort = vectorIndexPort;
    this.embeddingPort = embeddingPort;
    this.mapper = mapper;
  }

  @Override
  public List<KnowledgeHitResult> execute(SearchKnowledgeCriteria criteria) {
    List<KnowledgeCollection> collections = collections(criteria);
    if (collections.isEmpty()) {
      return List.of();
    }
    int limit = criteria.limit() == null
        ? DEFAULT_LIMIT : Math.clamp(criteria.limit(), 1, MAX_LIMIT);
    float[] query = embeddingPort.embedQuery(criteria.query());
    EmbeddingProfile active = embeddingPort.profile();
    for (KnowledgeCollection collection : collections) {
      if (!collection.embedding().equals(active)) {
        throw new EmbeddingModelMismatchException(
            collection.name(), collection.embedding().model(), active.model());
      }
    }
    return collections.stream()
        .flatMap(collection -> vectorIndexPort.search(collection.id(), query, limit).stream()
            .map(hit -> mapper.toHitResult(collection.name(), hit)))
        .sorted(Comparator.comparingDouble(KnowledgeHitResult::score).reversed())
        .limit(limit)
        .toList();
  }

  private List<KnowledgeCollection> collections(SearchKnowledgeCriteria criteria) {
    String name = criteria.collection();
    if (name == null || name.isBlank()) {
      return knowledgeCatalog.searchable(criteria.workingDirectory());
    }
    KnowledgeCollection collection =
        knowledgeCatalog.resolve(name, criteria.workingDirectory());
    if (!collection.enabled()) {
      throw new CollectionNotFoundException(collection.name());
    }
    return List.of(collection);
  }
}
