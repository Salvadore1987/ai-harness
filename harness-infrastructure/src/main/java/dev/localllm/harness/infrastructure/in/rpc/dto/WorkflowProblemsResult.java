package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.validate}.
 *
 * @param problems problems of the workflow
 */
public record WorkflowProblemsResult(
    List<WorkflowProblemDto> problems) {
}
