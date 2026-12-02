package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.model.LlmProvider;

import static org.assertj.core.api.Assertions.assertThat;

class ModelErrorHandlerTest {

  private final ModelErrorHandler handler = new ModelErrorHandler();

  @Test
  void describe_UnknownClaudeModel_SuggestsTheModelListInsteadOfPull() {
    // Arrange
    ModelNotFoundException error = new ModelNotFoundException(LlmProvider.ANTHROPIC, "claude-x");

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message)
        .isEqualTo("Модель claude-x не найдена в Claude API. Доступные модели: /list");
  }
}
