package dev.localllm.harness.infrastructure.out.workflow.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowNodeType;

/**
 * A node in a workflow file.
 *
 * @param type what the node does
 * @param agent name of the agent that does the work, instead of a model and tools
 * @param provider provider id of an agent
 * @param model model tag of an agent
 * @param thinking whether an agent reasons before it answers
 * @param tools tools of an agent
 * @param prompt template of the prompt
 * @param outcomes ids of the next nodes by outcome
 * @param maxVisits how many times a run may enter the node
 * @param onLimit decision the run goes to when the node has used up its visits
 * @param position place in the editor
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record WorkflowFileNode(
    @Nullable WorkflowNodeType type,
    @Nullable String agent,
    @Nullable String provider,
    @Nullable String model,
    @Nullable Boolean thinking,
    @Nullable List<String> tools,
    @Nullable String prompt,
    @Nullable Map<String, List<String>> outcomes,
    @Nullable Integer maxVisits,
    @Nullable String onLimit,
    @Nullable WorkflowFilePosition position) {
}
