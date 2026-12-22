package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.changed}, sent after every stored snapshot.
 *
 * @param runId id of the run
 * @param status state in lower case
 * @param nodeId the node whose state changed, {@code null} if only the run did
 * @param active nodes that work, wait or are next
 * @param nodes states of the entered nodes
 * @param result answer of the last node of a completed run
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunChangedParams(
    String runId,
    String status,
    @Nullable String nodeId,
    List<String> active,
    Map<String, WorkflowNodeStateDto> nodes,
    @Nullable String result) {
}
