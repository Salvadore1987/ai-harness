package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

import static org.assertj.core.api.Assertions.assertThat;

class LlmErrorHandlerTest {

  private final LlmErrorHandler handler = new LlmErrorHandler();

  @Test
  void describe_UnreachableClaudeApi_PointsAtNetworkNotOllama() {
    // Arrange
    LlmUnavailableException error = new LlmUnavailableException(
        ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, "https://api.anthropic.com", new IllegalStateException());

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message)
        .isEqualTo("Claude API недоступен на https://api.anthropic.com. "
            + "Проверьте сеть и ANTHROPIC_BASE_URL")
        .doesNotContain("ollama");
  }

  @Test
  void describe_ClaudeApiError_NamesClaudeApi() {
    // Arrange
    LlmResponseException error =
        new LlmResponseException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC,
            "Claude API answered 529: overloaded");

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Ошибка Claude API: Claude API answered 529: overloaded");
  }

  @Test
  void describe_OllamaError_NamesOllama() {
    // Arrange
    LlmResponseException error = new LlmResponseException(ProviderId.OLLAMA, ProviderKind.OLLAMA,
        "boom");

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Ошибка Ollama: boom");
  }
}
