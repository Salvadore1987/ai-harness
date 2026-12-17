package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code session.delete}.
 *
 * @param sessionId id of the deleted session
 */
public record SessionDeleteResult(String sessionId) {
}
