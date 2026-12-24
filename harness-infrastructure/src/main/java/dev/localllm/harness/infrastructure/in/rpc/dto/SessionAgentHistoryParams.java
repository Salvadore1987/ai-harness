package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.agentHistory}.
 *
 * @param sessionId stored chat that ran the agent
 * @param subagentId id of the {@code agent_run} call
 */
public record SessionAgentHistoryParams(
    @Nullable String sessionId,
    @Nullable String subagentId) {
}
