package dev.localllm.harness.application.model;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;

/**
 * Why a node failed.
 *
 * @param reason kind of the failure
 * @param message its details
 */
public record NodeFailure(Reason reason, String message) {
}
