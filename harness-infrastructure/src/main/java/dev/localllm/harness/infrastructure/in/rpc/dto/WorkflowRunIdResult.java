package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code workflow.run.resume} and {@code workflow.run.decide}.
 *
 * @param runId id of the run
 */
public record WorkflowRunIdResult(
    String runId) {
}
