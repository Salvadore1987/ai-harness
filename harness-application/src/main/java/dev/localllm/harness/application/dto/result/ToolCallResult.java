package dev.localllm.harness.application.dto.result;

/**
 * A tool call the model requested, as stored in the history.
 *
 * @param callId id that links the call with its result
 * @param name tool name
 * @param arguments arguments as a JSON object text
 */
public record ToolCallResult(String callId, String name, String arguments) {
}
