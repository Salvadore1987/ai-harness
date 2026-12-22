package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.save}.
 *
 * @param revision new revision of the file
 * @param problems problems of the saved workflow
 */
public record WorkflowSavedResult(
    String revision, List<WorkflowProblemDto> problems) {
}
