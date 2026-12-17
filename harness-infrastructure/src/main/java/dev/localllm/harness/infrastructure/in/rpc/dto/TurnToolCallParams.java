package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code turn.toolCall}.
 *
 * @param turnId id of the turn
 * @param callId id that links the call with its result
 * @param name tool name
 * @param arguments arguments as a JSON object text
 */
public record TurnToolCallParams(String turnId, String callId, String name, String arguments) {
}
