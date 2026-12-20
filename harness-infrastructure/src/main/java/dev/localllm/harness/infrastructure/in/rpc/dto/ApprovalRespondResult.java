package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code approval.respond}.
 *
 * @param accepted whether the question was still open
 */
public record ApprovalRespondResult(boolean accepted) {
}
