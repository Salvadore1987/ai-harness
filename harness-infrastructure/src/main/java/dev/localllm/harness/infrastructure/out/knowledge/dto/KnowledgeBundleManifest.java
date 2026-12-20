package dev.localllm.harness.infrastructure.out.knowledge.dto;

import java.time.Instant;
import java.util.List;

/**
 * {@code manifest.json} of an exported collection.
 *
 * @param version format version
 * @param name slug of the collection
 * @param scope {@code GLOBAL} or {@code PROJECT}
 * @param sources where its documents came from
 * @param embedding model of the vectors
 * @param chunking how its documents were cut
 * @param chunks number of chunks, also the rows of {@code vectors.npy}
 * @param createdAt time of the export
 */
public record KnowledgeBundleManifest(
    int version,
    String name,
    String scope,
    List<Source> sources,
    Embedding embedding,
    KnowledgeManifest.Chunking chunking,
    int chunks,
    Instant createdAt) {

  /**
   * A source of the collection.
   *
   * @param kind {@code FOLDER}, {@code FILE}, {@code SESSION} or {@code IMPORTED}
   * @param name short name the document paths begin with
   */
  public record Source(String kind, String name) {
  }

  /**
   * The embedding model, with everything a query needs to match the vectors.
   *
   * @param provider provider of the model
   * @param model model name
   * @param dimensions vector length
   * @param normalized whether the vectors have unit length
   * @param distance metric to search with
   * @param documentPrefix text before every document
   * @param queryInstruction text before every query
   */
  public record Embedding(String provider, String model, int dimensions, boolean normalized,
      String distance, String documentPrefix, String queryInstruction) {
  }
}
