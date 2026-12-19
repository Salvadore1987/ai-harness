package dev.localllm.harness.application.model;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A single message of the conversation history sent to the model.
 *
 * <p>Readable model reasoning (thinking) is never part of the content: it is streamed to the user
 * only. A provider that needs its reasoning back, such as Claude with signed thinking blocks,
 * keeps it in the opaque {@link #providerState()} of the assistant message. An assistant message
 * may carry the tool calls it requested; a {@link Role#TOOL_RESULT} message carries the output of
 * one call and references it.
 *
 * @param role author of the message
 * @param content message text; the tool output for {@link Role#TOOL_RESULT}
 * @param toolCalls tool calls requested by an assistant message, empty otherwise
 * @param toolCallId call answered by a {@link Role#TOOL_RESULT} message, {@code null} otherwise
 * @param toolName tool of the answered call, {@code null} for other roles
 * @param providerState data of the provider that answered, returned to it unchanged;
 *     {@code null} if it has none
 * @param toolError the tool of a {@link Role#TOOL_RESULT} message failed or was stopped;
 *     {@code false} for other roles
 */
public record ChatMessage(
    Role role,
    String content,
    List<ToolCall> toolCalls,
    @Nullable String toolCallId,
    @Nullable String toolName,
    @Nullable ProviderState providerState,
    boolean toolError) {

  /**
   * Makes the tool call list immutable.
   *
   * @param role author of the message
   * @param content message text
   * @param toolCalls requested tool calls
   * @param toolCallId answered call
   * @param toolName tool of the answered call
   * @param providerState data of the provider that answered
   * @param toolError the tool failed or was stopped
   */
  public ChatMessage {
    toolCalls = List.copyOf(toolCalls);
  }

  /**
   * Creates a message without provider data.
   *
   * @param role author of the message
   * @param content message text
   * @param toolCalls requested tool calls
   * @param toolCallId answered call
   * @param toolName tool of the answered call
   */
  public ChatMessage(Role role, String content, List<ToolCall> toolCalls,
      @Nullable String toolCallId, @Nullable String toolName) {
    this(role, content, toolCalls, toolCallId, toolName, null, false);
  }

  /**
   * Creates a plain text message without tool calls.
   *
   * @param role author of the message
   * @param content message text
   */
  public ChatMessage(Role role, String content) {
    this(role, content, List.of(), null, null);
  }

  /**
   * Creates an assistant message with the tool calls it requested.
   *
   * @param content answer text, possibly empty
   * @param toolCalls requested tool calls
   * @return assistant message
   */
  public static ChatMessage assistant(String content, List<ToolCall> toolCalls) {
    return assistant(content, toolCalls, null);
  }

  /**
   * Creates an assistant message with the tool calls it requested and the data the provider
   * needs back.
   *
   * @param content answer text, possibly empty
   * @param toolCalls requested tool calls
   * @param providerState data of the provider that answered, {@code null} if it has none
   * @return assistant message
   */
  public static ChatMessage assistant(
      String content, List<ToolCall> toolCalls, @Nullable ProviderState providerState) {
    return new ChatMessage(Role.ASSISTANT, content, toolCalls, null, null, providerState, false);
  }

  /**
   * Creates the message that returns a tool result to the model.
   *
   * @param result outcome of the call
   * @return tool result message
   */
  public static ChatMessage toolResult(ToolResult result) {
    return new ChatMessage(Role.TOOL_RESULT, result.output(), List.of(), result.callId(),
        result.toolName(), null, result.error());
  }
}
