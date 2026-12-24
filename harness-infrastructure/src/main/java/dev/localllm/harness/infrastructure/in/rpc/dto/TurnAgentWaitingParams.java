package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.agentWaiting}: an agent waits for the right to change files.
 *
 * @param turnId id of the turn
 * @param subagentId id of the {@code agent_run} call of the agent
 * @param agent name of the agent
 * @param writer name of the agent that changes files now; absent when the wait is over
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TurnAgentWaitingParams(
    String turnId,
    String subagentId,
    String agent,
    @Nullable String writer) {
}
