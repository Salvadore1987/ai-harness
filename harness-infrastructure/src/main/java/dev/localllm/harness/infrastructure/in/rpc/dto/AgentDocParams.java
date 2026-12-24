package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.doc}.
 *
 * @param cwd project directory
 * @param path file to write, as in {@code agent.export}
 */
public record AgentDocParams(
    @Nullable String cwd,
    @Nullable String path) {
}
