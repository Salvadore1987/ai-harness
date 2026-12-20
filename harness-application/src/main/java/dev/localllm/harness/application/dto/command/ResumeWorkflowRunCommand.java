package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Goes on with a stopped run.
 *
 * @param runId the run
 */
public record ResumeWorkflowRunCommand(WorkflowRunId runId) {
}
