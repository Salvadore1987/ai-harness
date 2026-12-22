package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Cancels a run.
 *
 * @param runId the run
 */
public record CancelWorkflowRunCommand(WorkflowRunId runId) {
}
