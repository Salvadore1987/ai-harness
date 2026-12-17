package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code turn.thinking} and {@code turn.content}: a streamed fragment.
 *
 * @param turnId id of the turn
 * @param text next fragment
 */
public record TurnTextParams(String turnId, String text) {
}
