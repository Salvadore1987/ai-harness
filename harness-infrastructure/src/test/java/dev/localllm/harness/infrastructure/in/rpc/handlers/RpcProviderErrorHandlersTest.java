package dev.localllm.harness.infrastructure.in.rpc.handlers;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.ActiveProviderDeletionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.exception.ProviderConnectionException.Reason;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.model.ProviderId;

class RpcProviderErrorHandlersTest {

  private static final ProviderId WORK = ProviderId.of("work");

  @Test
  void describe_ConfigurationErrors_ExplainThemWithoutCliHints() {
    // Arrange
    RpcProviderConfigErrorHandler handler = new RpcProviderConfigErrorHandler();

    // Act & Assert
    assertThat(handler.describe(
        new InvalidProviderDefinitionException(Problem.KEY_REQUIRED, "no key")))
        .isEqualTo("Настройки провайдера не приняты: провайдеру нужен API-ключ (no key)");
    assertThat(handler.describe(new ProviderAlreadyExistsException(WORK)))
        .isEqualTo("Провайдер work уже есть");
    assertThat(handler.describe(new ProviderNotFoundException(WORK))).contains("не настроен");
    assertThat(handler.describe(new ReadOnlyProviderException(WORK)))
        .contains("переменными окружения");
    assertThat(handler.describe(new ActiveProviderDeletionException(WORK)))
        .contains("переключитесь на другой").doesNotContain("harness ");
    assertThat(handler.supports(new ProviderNotFoundException(WORK))).isTrue();
  }

  @Test
  void describe_FailedTry_NamesTheReason() {
    // Arrange
    RpcProviderConnectionErrorHandler handler = new RpcProviderConnectionErrorHandler();

    // Act & Assert
    assertThat(handler.describe(
        new ProviderConnectionException(WORK, Reason.CREDENTIALS_REJECTED, "401", null)))
        .isEqualTo("Провайдер work отклонил API-ключ");
    assertThat(handler.describe(
        new ProviderConnectionException(WORK, Reason.UNREACHABLE, "refused", null)))
        .contains("не отвечает", "refused");
    assertThat(handler.describe(
        new ProviderConnectionException(WORK, Reason.MODEL_NOT_FOUND, "x", null)))
        .contains("модель по умолчанию");
    assertThat(handler.describe(
        new ProviderConnectionException(WORK, Reason.FAILED, "429", null)))
        .contains("ответил ошибкой: 429");
  }
}
