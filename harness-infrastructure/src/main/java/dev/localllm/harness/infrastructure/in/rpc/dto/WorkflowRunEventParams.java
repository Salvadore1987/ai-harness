package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.event}: what an agent did. Texts come in fragments.
 *
 * @param runId id of the run
 * @param nodeId id of the node
 * @param visit number of the visit
 * @param kind {@code thinking}, {@code content}, {@code toolCall}, {@code toolResult} or
 *     {@code failure}
 * @param text fragment of a text
 * @param toolCall the call
 * @param toolResult the end of a call
 * @param failure why the visit failed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunEventParams(
    String runId,
    String nodeId,
    int visit,
    String kind,
    @Nullable String text,
    @Nullable ToolCallDto toolCall,
    @Nullable WorkflowToolResultDto toolResult,
    @Nullable WorkflowNodeFailureDto failure) {
}
