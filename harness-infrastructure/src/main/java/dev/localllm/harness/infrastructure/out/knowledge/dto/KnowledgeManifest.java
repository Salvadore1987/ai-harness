package dev.localllm.harness.infrastructure.out.knowledge.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * {@code manifest.json} of a collection.
 *
 * @param version format version
 * @param id UUIDv7 of the collection
 * @param name slug
 * @param scope {@code GLOBAL} or {@code PROJECT}
 * @param cwd project directory of a project collection
 * @param sources where its documents come from
 * @param embedding model of its vectors
 * @param chunking how its documents are cut
 * @param enabled whether searches use it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeManifest(
    int version,
    String id,
    String name,
    String scope,
    @Nullable String cwd,
    List<Source> sources,
    Embedding embedding,
    Chunking chunking,
    boolean enabled) {

  /**
   * A source of the collection.
   *
   * @param kind {@code FOLDER}, {@code FILE} or {@code SESSION}
   * @param location path or session id
   */
  public record Source(String kind, String location) {
  }

  /**
   * The embedding model.
   *
   * @param provider provider of the model
   * @param model model name
   * @param dimensions vector length
   * @param documentPrefix text before every document
   * @param queryInstruction text before every query
   */
  public record Embedding(String provider, String model, int dimensions, String documentPrefix,
      String queryInstruction) {
  }

  /**
   * Chunk size.
   *
   * @param maxChars longest chunk
   * @param overlapChars overlap of line windows
   */
  public record Chunking(int maxChars, int overlapChars) {
  }
}
