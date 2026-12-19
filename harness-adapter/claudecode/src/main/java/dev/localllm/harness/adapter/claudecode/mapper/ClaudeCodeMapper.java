package dev.localllm.harness.adapter.claudecode.mapper;

import java.time.Duration;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.adapter.claudecode.dto.IterationDto;
import dev.localllm.harness.adapter.claudecode.dto.UsageDto;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.TurnStatus;

/**
 * Converts the outcome of a Claude Code turn into the core model.
 */
@Mapper(imports = List.class)
public interface ClaudeCodeMapper {

  /**
   * Token counters of a turn: the prompt of its last model request, which tells how full the
   * context is, and everything the turn generated.
   *
   * @param usage counters of the {@code result} event
   * @return usage
   */
  @Mapping(target = "promptTokens", expression = "java(promptTokens(usage))")
  @Mapping(target = "completionTokens", source = "outputTokens")
  TokenUsage toTokenUsage(UsageDto usage);

  /**
   * The outcome of a turn; the provider state carries the Claude Code session.
   *
   * @param content answer text
   * @param status how the turn ended
   * @param usage token counters
   * @param elapsed duration of the turn
   * @param providerState session of the engine
   * @return the outcome
   */
  @Mapping(target = "content", source = "content")
  @Mapping(target = "status", source = "status")
  @Mapping(target = "usage", source = "usage")
  @Mapping(target = "elapsed", source = "elapsed")
  @Mapping(target = "providerState", source = "providerState")
  @Mapping(target = "toolCalls", expression = "java(List.of())")
  @Mapping(target = "toolCallError", ignore = true)
  ChatCompletion toCompletion(String content, TurnStatus status, TokenUsage usage,
      Duration elapsed, ProviderState providerState);

  /**
   * Prompt tokens of the last model request, cached ones included; the sums of the turn when the
   * requests are not listed.
   *
   * @param usage counters of the turn
   * @return prompt tokens
   */
  default int promptTokens(UsageDto usage) {
    List<IterationDto> iterations = usage.iterations();
    if (iterations == null || iterations.isEmpty()) {
      return usage.inputTokens() + usage.cacheCreationInputTokens()
          + usage.cacheReadInputTokens();
    }
    IterationDto last = iterations.getLast();
    return last.inputTokens() + last.cacheCreationInputTokens() + last.cacheReadInputTokens();
  }

  /**
   * Counters of a turn without usage, such as an interrupted one.
   *
   * @param usage counters, {@code null} if the event had none
   * @return usage
   */
  default TokenUsage toTokenUsageOrEmpty(@Nullable UsageDto usage) {
    return usage == null ? TokenUsage.EMPTY : toTokenUsage(usage);
  }
}
