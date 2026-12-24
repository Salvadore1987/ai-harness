package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.toolCall}.
 *
 * @param turnId id of the turn
 * @param callId id that links the call with its result
 * @param name tool name
 * @param arguments arguments as a JSON object text
 * @param subagentId id of the {@code agent_run} call whose agent did it, absent for the chat
 * @param parentSubagentId id of the call that started the calling agent, absent for the first
 *     level
 * @param agent name of the agent, absent with {@code subagentId}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TurnToolCallParams(
    String turnId,
    String callId,
    String name,
    String arguments,
    @Nullable String subagentId,
    @Nullable String parentSubagentId,
    @Nullable String agent) {
}
