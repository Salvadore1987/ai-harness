package dev.localllm.harness.adapter.anthropic.mapper;

import java.util.Optional;

import com.anthropic.models.messages.Usage;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.TokenUsage;

import static org.assertj.core.api.Assertions.assertThat;

class UsageAnthropicMapperTest {

  private final UsageAnthropicMapper mapper = Mappers.getMapper(UsageAnthropicMapper.class);

  @Test
  void toTokenUsage_WithCacheCounters_CountsThemAsPrompt() {
    // Arrange
    Usage start = usage(100L, 20L, 30L);

    // Act
    TokenUsage usage = mapper.toTokenUsage(start, 42);

    // Assert
    assertThat(usage).isEqualTo(new TokenUsage(150, 42));
  }

  @Test
  void toTokenUsage_WithoutCacheCounters_CountsInputTokensOnly() {
    // Arrange
    Usage start = usage(100L, null, null);

    // Act
    TokenUsage usage = mapper.toTokenUsage(start, 0);

    // Assert
    assertThat(usage).isEqualTo(new TokenUsage(100, 0));
  }

  private static Usage usage(long input, Long cacheCreation, Long cacheRead) {
    return Usage.builder()
        .inputTokens(input)
        .outputTokens(1)
        .cacheCreationInputTokens(cacheCreation)
        .cacheReadInputTokens(cacheRead)
        .cacheCreation(Optional.empty())
        .inferenceGeo(Optional.empty())
        .serverToolUse(Optional.empty())
        .outputTokensDetails(Optional.empty())
        .serviceTier(Optional.empty())
        .speed(Optional.empty())
        .build();
  }
}
