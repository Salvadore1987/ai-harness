package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException.Reason;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderErrorHandlerTest {

  private final ProviderErrorHandler handler = new ProviderErrorHandler();

  @Test
  void describe_AnthropicWithoutKey_AsksToSetTheKey() {
    // Arrange
    ProviderUnavailableException error = new ProviderUnavailableException(ProviderId.ANTHROPIC,
        ProviderKind.ANTHROPIC);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void describe_AnthropicMissingFromTheEnvironment_AsksToSetTheKey() {
    // Arrange
    ProviderUnavailableException error =
        new ProviderUnavailableException(ProviderId.ANTHROPIC, null);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Провайдер anthropic недоступен: задайте ANTHROPIC_API_KEY");
  }

  @Test
  void describe_ProviderThatIsNotConfigured_SaysSo() {
    // Arrange
    ProviderUnavailableException error =
        new ProviderUnavailableException(new ProviderId("grok-work"), null);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Провайдер grok-work недоступен: такой провайдер не настроен");
  }

  @Test
  void describe_AnthropicWithRejectedKey_AsksToCheckTheKey() {
    // Arrange
    ProviderUnavailableException error = new ProviderUnavailableException(
        ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, Reason.CREDENTIALS_REJECTED,
            new IllegalStateException());

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo(
        "Провайдер anthropic недоступен: Claude API отклонил ключ, проверьте ANTHROPIC_API_KEY");
  }

  @Test
  void describe_OpenAiCompatibleWithRejectedKey_AsksToCheckTheKey() {
    // Arrange
    ProviderUnavailableException error = new ProviderUnavailableException(
        ProviderId.of("grok-work"), ProviderKind.OPENAI_COMPATIBLE, Reason.CREDENTIALS_REJECTED,
        new IllegalStateException());

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo(
        "Провайдер grok-work недоступен: провайдер отклонил API-ключ, проверьте его");
  }

  @Test
  void describe_OpenAiCompatibleWithoutKey_SaysTheKeyIsMissing() {
    // Arrange
    ProviderUnavailableException error = new ProviderUnavailableException(
        ProviderId.of("grok-work"), ProviderKind.OPENAI_COMPATIBLE);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message).isEqualTo("Провайдер grok-work недоступен: у провайдера нет API-ключа");
  }
}
