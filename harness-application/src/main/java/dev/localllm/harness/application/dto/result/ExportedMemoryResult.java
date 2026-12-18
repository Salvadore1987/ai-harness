package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Exported memory.
 *
 * @param markdown the document
 * @param file absolute path of the written file; {@code null} if no file was requested
 */
public record ExportedMemoryResult(String markdown, @Nullable Path file) {
}
