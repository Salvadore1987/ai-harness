package dev.localllm.harness.adapter.claudecode.mapper;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.claudecode.dto.IterationDto;
import dev.localllm.harness.adapter.claudecode.dto.UsageDto;
import dev.localllm.harness.application.model.TokenUsage;

import static org.assertj.core.api.Assertions.assertThat;

class ClaudeCodeMapperTest {

  private final ClaudeCodeMapper mapper = Mappers.getMapper(ClaudeCodeMapper.class);

  @Test
  void toTokenUsage_WithIterations_TakesThePromptOfTheLastRequest() {
    // Arrange
    UsageDto usage = new UsageDto(4, 741, 1847, 73, List.of(
        new IterationDto(2, 649, 599, 24), new IterationDto(2, 92, 1248, 18)));

    // Act
    TokenUsage result = mapper.toTokenUsage(usage);

    // Assert
    assertThat(result).isEqualTo(new TokenUsage(2 + 92 + 1248, 73));
  }

  @Test
  void toTokenUsage_WithoutIterations_SumsTheTurn() {
    // Arrange
    UsageDto usage = new UsageDto(4, 10, 100, 5, null);

    // Act
    TokenUsage result = mapper.toTokenUsage(usage);

    // Assert
    assertThat(result).isEqualTo(new TokenUsage(114, 5));
  }

  @Test
  void toTokenUsageOrEmpty_NoUsage_IsEmpty() {
    // Arrange
    // Act
    TokenUsage result = mapper.toTokenUsageOrEmpty(null);

    // Assert
    assertThat(result).isEqualTo(TokenUsage.EMPTY);
  }
}
