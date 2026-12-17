package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code turn.cancel}.
 *
 * @param cancelled whether that turn was running and was asked to stop
 */
public record TurnCancelResult(boolean cancelled) {
}
