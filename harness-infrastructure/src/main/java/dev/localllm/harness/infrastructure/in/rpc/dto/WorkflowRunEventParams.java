package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.event}: what an agent did. Texts come in fragments.
 *
 * @param runId id of the run
 * @param nodeId id of the node
 * @param visit number of the visit
 * @param kind {@code thinking}, {@code content}, {@code toolCall}, {@code toolResult},
 *     {@code failure} or {@code agentWaiting}
 * @param text fragment of a text
 * @param toolCall the call
 * @param toolResult the end of a call
 * @param failure why the visit failed
 * @param writer for {@code agentWaiting}, name of the agent that changes files now; absent when
 *     the wait is over
 * @param subagentId id of the {@code agent_run} call whose agent did it, absent for the agent of
 *     the node
 * @param parentSubagentId id of the call that started the calling agent, absent for the first
 *     level
 * @param agent name of the agent, absent with {@code subagentId}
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
    @Nullable WorkflowNodeFailureDto failure,
    @Nullable String writer,
    @Nullable String subagentId,
    @Nullable String parentSubagentId,
    @Nullable String agent) {
}
