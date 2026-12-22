package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code workflow.run.cancel}.
 *
 * @param cancelled whether the run was running or waiting
 */
public record WorkflowRunCancelResult(
    boolean cancelled) {
}
