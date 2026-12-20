package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A named index of documents the model searches by meaning.
 *
 * @param id identifier, also the folder of the index
 * @param name slug, unique in its scope
 * @param scope who sees it
 * @param project project directory of a {@link KnowledgeScope#PROJECT} collection;
 *     {@code null} for a global one
 * @param sources where its documents come from
 * @param embedding model its vectors were made with, fixed at creation
 * @param chunking how its documents are cut
 * @param enabled whether searches use it
 */
public record KnowledgeCollection(
    KnowledgeCollectionId id,
    String name,
    KnowledgeScope scope,
    @Nullable Path project,
    List<KnowledgeSource> sources,
    EmbeddingProfile embedding,
    ChunkingPolicy chunking,
    boolean enabled) {

  /**
   * Copies the sources.
   */
  public KnowledgeCollection {
    sources = List.copyOf(sources);
  }
}
