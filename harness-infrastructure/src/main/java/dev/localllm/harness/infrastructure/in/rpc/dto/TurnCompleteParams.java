package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code turn.complete}.
 *
 * @param turnId id of the turn
 * @param status {@code completed}, {@code cancelled} or {@code interrupted}
 * @param promptTokens tokens of the prompt, 0 when the server did not report them
 * @param completionTokens tokens of the answer, 0 when the server did not report them
 * @param durationMs duration of the turn
 */
public record TurnCompleteParams(
    String turnId,
    String status,
    int promptTokens,
    int completionTokens,
    long durationMs) {
}
