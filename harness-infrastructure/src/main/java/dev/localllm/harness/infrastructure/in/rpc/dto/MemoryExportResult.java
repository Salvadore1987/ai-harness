package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Result of {@code memory.export}.
 *
 * @param markdown the exported document
 * @param path absolute path of the written file; {@code null} if no file was requested
 */
public record MemoryExportResult(String markdown, @Nullable String path) {
}
