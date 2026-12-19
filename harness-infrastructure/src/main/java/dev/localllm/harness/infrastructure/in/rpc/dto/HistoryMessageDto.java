package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A message of a stored conversation.
 *
 * @param role {@code user}, {@code assistant} or {@code tool_result}
 * @param content message text or tool output
 * @param toolCalls tool calls of an assistant message, empty otherwise
 * @param toolCallId call a tool result answers, {@code null} for other roles
 * @param toolName tool of a tool result, {@code null} for other roles
 * @param toolError the tool of a tool result failed or was stopped; {@code false} otherwise
 * @param status {@code completed}, {@code cancelled} or {@code interrupted}: how the turn of an
 *     assistant message ended; {@code null} for other roles
 */
public record HistoryMessageDto(
    String role,
    String content,
    List<ToolCallDto> toolCalls,
    @Nullable String toolCallId,
    @Nullable String toolName,
    boolean toolError,
    @Nullable String status) {
}
