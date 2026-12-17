package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.Role;

/**
 * One message of a stored conversation; system messages are not exposed.
 *
 * @param role {@link Role#USER}, {@link Role#ASSISTANT} or {@link Role#TOOL_RESULT}
 * @param content message text or tool output
 * @param toolCalls tool calls of an assistant message, empty otherwise
 * @param toolCallId call a tool result answers, {@code null} for other roles
 * @param toolName tool of a tool result, {@code null} for other roles
 */
public record HistoryMessageResult(
    Role role,
    String content,
    List<ToolCallResult> toolCalls,
    @Nullable String toolCallId,
    @Nullable String toolName) {

  /**
   * Keeps an immutable copy of the tool calls.
   */
  public HistoryMessageResult {
    toolCalls = List.copyOf(toolCalls);
  }
}
