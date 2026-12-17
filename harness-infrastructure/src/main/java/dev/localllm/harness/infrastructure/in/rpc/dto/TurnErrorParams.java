package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code turn.error}: the turn failed, no {@code turn.complete} follows.
 *
 * @param turnId id of the turn
 * @param code harness code as a number, as in error responses
 * @param message user-facing message in Russian
 */
public record TurnErrorParams(String turnId, int code, String message) {
}
