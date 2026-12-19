package dev.localllm.harness.infrastructure.in.cli.handlers;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.exception.ProviderConnectionException.Reason;
import dev.localllm.harness.application.model.ProviderId;

class ProviderConnectionErrorHandlerTest {

  private final ProviderConnectionErrorHandler handler = new ProviderConnectionErrorHandler();

  @ParameterizedTest
  @CsvSource({
      "UNREACHABLE, 'Провайдер work не отвечает, проверьте адрес и сеть: boom'",
      "CREDENTIALS_REJECTED, 'harness providers edit work --set-key'",
      "MODEL_NOT_FOUND, 'не знает модель по умолчанию: boom'",
      "FAILED, 'Провайдер work ответил ошибкой: boom'"})
  void describe_FailedTry_NamesTheReasonAndTheFix(Reason reason, String expected) {
    // Arrange
    ProviderConnectionException error =
        new ProviderConnectionException(ProviderId.of("work"), reason, "boom", null);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(handler.supports(error)).isTrue();
    assertThat(message).contains(expected);
  }
}
