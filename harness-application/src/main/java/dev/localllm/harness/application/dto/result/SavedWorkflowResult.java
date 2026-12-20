package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.WorkflowProblem;

/**
 * A written workflow file.
 *
 * @param revision its new revision
 * @param problems broken rules that keep it from running
 */
public record SavedWorkflowResult(String revision, List<WorkflowProblem> problems) {
}
