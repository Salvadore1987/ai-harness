package dev.localllm.harness.adapter.openai.mapper;

import com.openai.models.completions.CompletionUsage;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.TokenUsage;

import static org.assertj.core.api.Assertions.assertThat;

class UsageOpenAiMapperTest {

  private final UsageOpenAiMapper mapper = Mappers.getMapper(UsageOpenAiMapper.class);

  @Test
  void toTokenUsage_WithCounters_TakesPromptAndCompletionTokens() {
    // Arrange
    CompletionUsage usage = CompletionUsage.builder()
        .promptTokens(120).completionTokens(35).totalTokens(155).build();

    // Act
    TokenUsage tokens = mapper.toTokenUsage(usage);

    // Assert
    assertThat(tokens).isEqualTo(new TokenUsage(120, 35));
  }
}
