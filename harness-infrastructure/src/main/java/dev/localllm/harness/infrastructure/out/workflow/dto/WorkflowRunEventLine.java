package dev.localllm.harness.infrastructure.out.workflow.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;

/**
 * A line of the {@code events.jsonl} of a workflow run.
 *
 * @param node id of the node
 * @param visit number of the visit
 * @param kind what happened
 * @param text reasoning or answer
 * @param call the tool call
 * @param result the outcome of a call
 * @param failure why the visit failed
 * @param subAgent the called agent that did it; missing for the agent of the node
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunEventLine(
    String node,
    int visit,
    NodeEvent.Kind kind,
    @Nullable String text,
    @Nullable ToolCall call,
    @Nullable ToolResult result,
    @Nullable NodeFailure failure,
    @Nullable SubAgentCall subAgent) {
}
