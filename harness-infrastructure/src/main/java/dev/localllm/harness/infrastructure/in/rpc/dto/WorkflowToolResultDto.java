package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * The end of a tool call of an agent node.
 *
 * @param callId id of the call
 * @param name tool name
 * @param ok whether it succeeded
 * @param output output, or the headline of a diff
 * @param truncated whether the output was cut
 * @param durationMs duration
 * @param diff unified diff of {@code edit_file}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowToolResultDto(
    String callId,
    String name,
    boolean ok,
    String output,
    boolean truncated,
    long durationMs,
    @Nullable String diff) {
}
