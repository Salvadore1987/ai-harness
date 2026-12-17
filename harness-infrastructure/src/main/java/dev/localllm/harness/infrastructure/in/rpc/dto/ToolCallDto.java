package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A tool call of an assistant message.
 *
 * @param callId id that links the call with its result
 * @param name tool name
 * @param arguments arguments as a JSON object text
 */
public record ToolCallDto(String callId, String name, String arguments) {
}
