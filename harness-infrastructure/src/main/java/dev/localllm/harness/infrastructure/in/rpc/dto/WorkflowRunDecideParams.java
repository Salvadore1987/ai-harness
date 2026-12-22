package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.decide}.
 *
 * @param runId id of the run
 * @param nodeId the waiting decision
 * @param outcome the chosen outcome
 * @param comment what the next nodes should know
 */
public record WorkflowRunDecideParams(
    @Nullable String runId,
    @Nullable String nodeId,
    @Nullable String outcome,
    @Nullable String comment) {
}
