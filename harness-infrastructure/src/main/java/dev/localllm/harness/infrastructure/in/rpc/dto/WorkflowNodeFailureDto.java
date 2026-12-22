package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Why a visit failed.
 *
 * @param reason reason in lower case, such as {@code outcome_missing}
 * @param message details
 */
public record WorkflowNodeFailureDto(
    String reason, String message) {
}
