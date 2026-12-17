package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code turn.send}: the turn runs on, reported by {@code turn.*} notifications.
 *
 * @param turnId id of the turn, UUIDv7
 */
public record TurnSendResult(String turnId) {
}
