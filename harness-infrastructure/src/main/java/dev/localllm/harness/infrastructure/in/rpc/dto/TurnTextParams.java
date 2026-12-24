package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.thinking} and {@code turn.content}: a streamed fragment.
 *
 * @param turnId id of the turn
 * @param text next fragment
 * @param subagentId id of the {@code agent_run} call whose agent did it, absent for the chat
 * @param parentSubagentId id of the call that started the calling agent, absent for the first
 *     level
 * @param agent name of the agent, absent with {@code subagentId}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TurnTextParams(
    String turnId,
    String text,
    @Nullable String subagentId,
    @Nullable String parentSubagentId,
    @Nullable String agent) {
}
