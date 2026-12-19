package dev.localllm.harness.infrastructure.in.cli.handlers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import dev.localllm.harness.application.exception.ActiveProviderDeletionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.model.ProviderId;

class ProviderConfigErrorHandlerTest {

  private static final ProviderId WORK = ProviderId.of("work");

  private final ProviderConfigErrorHandler handler = new ProviderConfigErrorHandler();

  static Stream<Arguments> errors() {
    return Stream.of(
        Arguments.of(new InvalidProviderDefinitionException(Problem.KEY_REQUIRED, "no key"),
            "провайдеру нужен API-ключ"),
        Arguments.of(new InvalidProviderDefinitionException(Problem.BASE_URL, "ftp://x"),
            "нужен адрес API вида http(s)://…, --base-url (ftp://x)"),
        Arguments.of(new ProviderAlreadyExistsException(WORK),
            "Провайдер work уже есть. Изменить: harness providers edit work"),
        Arguments.of(new ProviderNotFoundException(WORK), "Провайдер work не настроен"),
        Arguments.of(new ReadOnlyProviderException(WORK), "задан переменными окружения"),
        Arguments.of(new ActiveProviderDeletionException(WORK), "сначала выберите другой"));
  }

  @ParameterizedTest
  @MethodSource("errors")
  void describe_ProviderConfigurationError_ExplainsItInRussian(
      RuntimeException error, String expected) {
    // Act
    boolean supported = handler.supports(error);
    String message = handler.describe(error);

    // Assert
    assertThat(supported).isTrue();
    assertThat(message).contains(expected);
  }
}
