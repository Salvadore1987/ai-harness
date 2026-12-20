package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Answers a decision of a waiting run.
 *
 * @param runId the run
 * @param node id of the waiting node
 * @param outcome the chosen outcome
 * @param comment what the next nodes should know, may be empty
 */
public record DecideWorkflowNodeCommand(
    WorkflowRunId runId, String node, String outcome, String comment) {
}
