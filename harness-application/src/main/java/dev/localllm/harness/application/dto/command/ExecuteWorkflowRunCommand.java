package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Runs the nodes of a prepared run.
 *
 * @param runId the run
 */
public record ExecuteWorkflowRunCommand(WorkflowRunId runId) {
}
