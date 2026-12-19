package dev.localllm.harness.application.model;

import java.time.Instant;
import java.util.List;

/**
 * A collection on its way to another system. It has no absolute paths: every source has a short
 * name, and a document is {@code <source name>} or {@code <source name>/<path in the folder>}.
 *
 * @param name slug of the collection
 * @param scope who saw it
 * @param sources its sources, the location being the short name
 * @param embedding model of the vectors
 * @param chunking how the documents were cut
 * @param createdAt time of the export
 * @param chunks the chunks, in index order
 */
public record KnowledgeBundle(String name, KnowledgeScope scope, List<KnowledgeSource> sources,
    EmbeddingProfile embedding, ChunkingPolicy chunking, Instant createdAt,
    List<IndexedChunk> chunks) {

  /**
   * Copies the lists.
   */
  public KnowledgeBundle {
    sources = List.copyOf(sources);
    chunks = List.copyOf(chunks);
  }

  /**
   * Tells whether every chunk has its vector.
   *
   * @return {@code false} for a bundle exported without vectors
   */
  public boolean hasVectors() {
    return chunks.stream().allMatch(chunk -> chunk.vector() != null);
  }
}
