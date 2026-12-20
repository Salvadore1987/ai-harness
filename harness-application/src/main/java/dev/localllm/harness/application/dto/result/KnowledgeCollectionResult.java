package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.KnowledgeScope;

/**
 * A knowledge collection.
 *
 * @param id collection id
 * @param name slug
 * @param scope who sees it
 * @param project project directory of a project collection; {@code null} for a global one
 * @param sources where its documents come from
 * @param embeddingModel model its vectors were made with
 * @param dimensions length of its vectors
 * @param enabled whether searches use it
 * @param documents indexed documents
 * @param sizeBytes bytes its index takes on disk
 * @param indexing whether it is being indexed now
 */
public record KnowledgeCollectionResult(String id, String name, KnowledgeScope scope,
    @Nullable String project, List<KnowledgeSourceResult> sources, String embeddingModel,
    int dimensions, boolean enabled, int documents, long sizeBytes, boolean indexing) {

  /**
   * Copies the sources.
   */
  public KnowledgeCollectionResult {
    sources = List.copyOf(sources);
  }
}
