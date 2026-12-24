package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Result of {@code agent.export} and {@code agent.doc}.
 *
 * @param markdown the agent file or the document
 * @param path absolute path of the written file; {@code null} if no file was requested
 */
public record AgentExportResult(
    String markdown,
    @Nullable String path) {
}
