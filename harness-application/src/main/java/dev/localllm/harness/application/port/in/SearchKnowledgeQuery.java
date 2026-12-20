package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.EmbeddingModelMismatchException;

/**
 * Finds fragments of the knowledge base by meaning.
 */
public interface SearchKnowledgeQuery {

  /** Name of the tool that runs this query. */
  String TOOL_NAME = "knowledge_search";

  /**
   * Searches the enabled collections the session sees.
   *
   * @param criteria directory of the session, query, collection and limit
   * @return fragments of all searched collections, closest first
   * @throws CollectionNotFoundException if the session sees no enabled collection with the name
   * @throws EmbeddingModelMismatchException if a searched collection was indexed with another
   *     embedding model than the active one
   */
  List<KnowledgeHitResult> execute(SearchKnowledgeCriteria criteria);
}
