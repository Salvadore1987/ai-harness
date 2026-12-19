package dev.localllm.harness.adapter.openai.mapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.openai.core.JsonValue;
import com.openai.models.chat.completions.ChatCompletionAssistantMessageParam;
import com.openai.models.chat.completions.ChatCompletionMessageFunctionToolCall;
import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionSystemMessageParam;
import com.openai.models.chat.completions.ChatCompletionToolMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Converts the core conversation history into Chat Completions messages.
 *
 * <p>Reasoning goes back only to an API that needs it (DeepSeek, Kimi): as
 * {@code reasoning_content} of every assistant message, the reasoning the same provider gave,
 * kept in the {@link ProviderState} of the message, or an empty text for an answer of another
 * provider. Other APIs do not take reasoning in the history. A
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
    return toMessages(messages, null);
  }

  /**
   * Converts the history, keeping its order, and gives the assistant messages their reasoning.
   *
   * @param messages core messages, oldest first
   * @param reasoningOf provider whose reasoning is sent back; {@code null} to send none
   * @return request messages; an assistant message without text and calls is left out
   */
  default List<ChatCompletionMessageParam> toMessages(
      List<ChatMessage> messages, @Nullable ProviderId reasoningOf) {
    List<ChatCompletionMessageParam> params = new ArrayList<>(messages.size());
    for (ChatMessage message : messages) {
      switch (message.role()) {
        case SYSTEM -> params.add(ChatCompletionMessageParam.ofSystem(
            ChatCompletionSystemMessageParam.builder().content(message.content()).build()));
        case USER -> params.add(user(message.content()));
        case ASSISTANT -> assistant(message, reasoningOf).ifPresent(params::add);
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

  private Optional<ChatCompletionMessageParam> assistant(
      ChatMessage message, @Nullable ProviderId reasoningOf) {
    List<ToolCall> calls = message.toolCalls().stream()
        .filter(call -> !ToolCall.PARSE_ERROR.equals(call.name()))
        .toList();
    String content = message.content();
    if (content.isBlank() && calls.isEmpty()) {
      return Optional.empty();
    }
    ChatCompletionAssistantMessageParam.Builder builder =
        ChatCompletionAssistantMessageParam.builder();
    if (!content.isBlank()) {
      builder.content(content);
    }
    if (reasoningOf != null) {
      builder.putAdditionalProperty(
          "reasoning_content", JsonValue.from(reasoning(message, reasoningOf)));
    }
    calls.forEach(call -> builder.addToolCall(toFunctionToolCall(call)));
    return Optional.of(ChatCompletionMessageParam.ofAssistant(builder.build()));
  }

  private static String reasoning(ChatMessage message, ProviderId provider) {
    ProviderState state = message.providerState();
    return state != null && state.provider().equals(provider) ? state.data() : "";
  }

  private static ChatCompletionMessageParam user(String content) {
    return ChatCompletionMessageParam.ofUser(
        ChatCompletionUserMessageParam.builder().content(content).build());
  }
}
