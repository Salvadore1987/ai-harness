package dev.localllm.harness.application.dto.query;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Which run to read.
 *
 * @param runId the run
 */
public record GetWorkflowRunCriteria(WorkflowRunId runId) {
}
