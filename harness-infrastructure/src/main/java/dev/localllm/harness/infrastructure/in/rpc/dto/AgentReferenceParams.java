package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.get} and {@code agent.delete}.
 *
 * @param cwd project directory
 * @param name agent name
 * @param scope {@code global} or {@code project}; {@code agent.get} without it reads the agent the
 *     directory uses
 */
public record AgentReferenceParams(
    @Nullable String cwd,
    @Nullable String name,
    @Nullable String scope) {
}
