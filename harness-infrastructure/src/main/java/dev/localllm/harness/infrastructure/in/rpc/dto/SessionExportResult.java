package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Result of {@code session.export}.
 *
 * @param markdown the exported document
 * @param path absolute path of the written file; {@code null} if no file was requested
 */
public record SessionExportResult(String markdown, @Nullable String path) {
}
