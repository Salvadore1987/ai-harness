package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.run.start}.
 *
 * @param runId id of the new run
 * @param warnings problems that do not keep it from running
 */
public record WorkflowRunStartResult(
    String runId, List<WorkflowProblemDto> warnings) {
}
