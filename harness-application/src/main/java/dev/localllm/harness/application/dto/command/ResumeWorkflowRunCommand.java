package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Goes on with a stopped run.
 *
 * @param runId the run
 * @param reload whether to take the workflow file as it is now instead of the copy of the run
 */
public record ResumeWorkflowRunCommand(WorkflowRunId runId, boolean reload) {
}
