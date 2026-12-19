package dev.localllm.harness.infrastructure.out.knowledge.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * One line of {@code chunks.jsonl}. The last line of an ordinal wins; a chunk is alive while a
 * document of {@code files.jsonl} lists its ordinal.
 *
 * @param id UUIDv7 of the chunk
 * @param ordinal row of its vector in {@code vectors.f32}
 * @param source document path
 * @param text the chunk
 * @param startLine first line in the document
 * @param endLine last line in the document
 * @param title heading of the Markdown section
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JsonlChunkLine(
    String id,
    int ordinal,
    String source,
    String text,
    int startLine,
    int endLine,
    @Nullable String title) {
}
