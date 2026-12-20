package dev.localllm.harness.infrastructure.out.knowledge.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * One exported chunk: a line of {@code chunks.jsonl} or of the {@code jsonl} format.
 *
 * @param id UUIDv7 of the chunk
 * @param text the chunk
 * @param metadata where it comes from
 * @param embedding its vector; only in the {@code jsonl} format
 */
// Serialized, never compared.
@SuppressWarnings("ArrayRecordComponent")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record KnowledgeBundleLine(String id, String text, Metadata metadata,
    float @Nullable [] embedding) {

  /**
   * Where a chunk comes from.
   *
   * @param source name of the source in the manifest
   * @param path document path, beginning with the source name
   * @param startLine first line in the document
   * @param endLine last line in the document
   * @param title heading of the Markdown section
   * @param sessionId session of a saved conversation
   * @param sha256 hash of the document
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Metadata(String source, String path, int startLine, int endLine,
      @Nullable String title, @Nullable String sessionId, String sha256) {
  }
}
