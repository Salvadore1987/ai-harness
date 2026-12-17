package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.toolResult}.
 *
 * @param turnId id of the turn
 * @param callId call this result answers
 * @param name tool name
 * @param ok whether the call succeeded
 * @param output output sent to the model; {@code Edited <path>} when {@code diff} is present
 * @param truncated whether the output was cut
 * @param durationMs time the tool took
 * @param diff unified diff of a successful {@code edit_file}, absent otherwise
 */
public record TurnToolResultParams(
    String turnId,
    String callId,
    String name,
    boolean ok,
    String output,
    boolean truncated,
    long durationMs,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String diff) {
}
