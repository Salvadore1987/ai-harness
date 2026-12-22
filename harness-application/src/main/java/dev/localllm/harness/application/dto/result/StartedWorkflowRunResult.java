package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * A run that is ready to be executed.
 *
 * @param runId id of the run
 * @param warnings problems that do not keep the workflow from running
 */
public record StartedWorkflowRunResult(WorkflowRunId runId, List<WorkflowProblem> warnings) {
}
