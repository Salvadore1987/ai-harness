package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code workflow.delete} and {@code workflow.run.delete}.
 *
 * @param deleted whether there was something to delete
 */
public record WorkflowDeletedResult(
    boolean deleted) {
}
