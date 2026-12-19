package dev.localllm.harness.adapter.openai.mapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.openai.models.chat.completions.ChatCompletionAssistantMessageParam;
import com.openai.models.chat.completions.ChatCompletionMessageFunctionToolCall;
import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionSystemMessageParam;
import com.openai.models.chat.completions.ChatCompletionToolMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import org.mapstruct.Mapper;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Converts the core conversation history into Chat Completions messages.
 *
 * <p>Reasoning is never sent back: Chat Completions APIs do not take it in the history. A
 * {@link ToolCall#PARSE_ERROR} call stands for a tool call the harness could not read: the API
 * never saw it as a call, so it is not sent, and its result goes as a user message, because a
 * {@code tool} message must answer a call of the assistant.
 */
@Mapper
public interface ChatMessageOpenAiMapper {

  /**
   * Converts the history, keeping its order.
   *
   * @param messages core messages, oldest first
   * @return request messages; an assistant message without text and calls is left out
   */
  default List<ChatCompletionMessageParam> toMessages(List<ChatMessage> messages) {
    List<ChatCompletionMessageParam> params = new ArrayList<>(messages.size());
    for (ChatMessage message : messages) {
      switch (message.role()) {
        case SYSTEM -> params.add(ChatCompletionMessageParam.ofSystem(
            ChatCompletionSystemMessageParam.builder().content(message.content()).build()));
        case USER -> params.add(user(message.content()));
        case ASSISTANT -> {
          List<ToolCall> calls = message.toolCalls().stream()
              .filter(call -> !ToolCall.PARSE_ERROR.equals(call.name()))
              .toList();
          if (!message.content().isBlank() || !calls.isEmpty()) {
            params.add(assistant(message.content(), calls));
          }
        }
        case TOOL_RESULT -> params.add(ToolCall.PARSE_ERROR.equals(message.toolName())
            ? user(message.content())
            : ChatCompletionMessageParam.ofTool(ChatCompletionToolMessageParam.builder()
                .toolCallId(Objects.requireNonNullElse(message.toolCallId(), ""))
                .content(message.content())
                .build()));
      }
    }
    return params;
  }

  /**
   * Converts a tool call of the history.
   *
   * @param call core tool call
   * @return function call with its arguments as they were received
   */
  default ChatCompletionMessageFunctionToolCall toFunctionToolCall(ToolCall call) {
    return ChatCompletionMessageFunctionToolCall.builder()
        .id(call.id())
        .function(ChatCompletionMessageFunctionToolCall.Function.builder()
            .name(call.name())
            .arguments(call.argumentsJson())
            .build())
        .build();
  }

  private ChatCompletionMessageParam assistant(String content, List<ToolCall> calls) {
    ChatCompletionAssistantMessageParam.Builder builder =
        ChatCompletionAssistantMessageParam.builder();
    if (!content.isBlank()) {
      builder.content(content);
    }
    calls.forEach(call -> builder.addToolCall(toFunctionToolCall(call)));
    return ChatCompletionMessageParam.ofAssistant(builder.build());
  }

  private static ChatCompletionMessageParam user(String content) {
    return ChatCompletionMessageParam.ofUser(
        ChatCompletionUserMessageParam.builder().content(content).build());
  }
}
