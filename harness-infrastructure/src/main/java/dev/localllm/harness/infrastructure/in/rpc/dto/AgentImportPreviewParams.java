package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.import.preview}.
 *
 * @param cwd project directory
 * @param path file to import, a relative path is resolved against {@code cwd}
 */
public record AgentImportPreviewParams(
    @Nullable String cwd,
    @Nullable String path) {
}
