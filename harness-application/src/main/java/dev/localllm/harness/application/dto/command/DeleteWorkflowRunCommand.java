package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Deletes a run.
 *
 * @param runId the run
 */
public record DeleteWorkflowRunCommand(WorkflowRunId runId) {
}
