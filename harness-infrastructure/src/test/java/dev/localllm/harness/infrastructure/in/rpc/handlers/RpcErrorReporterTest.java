package dev.localllm.harness.infrastructure.in.rpc.handlers;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.exception.AgentLimitExceededException;
import dev.localllm.harness.application.exception.AnswerNotFoundException;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.exception.ThinkingNotSupportedException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;

import static org.assertj.core.api.Assertions.assertThat;

class RpcErrorReporterTest {

  private final RpcErrorReporter reporter = new RpcErrorReporter(
      List.of(new RpcProtocolErrorHandler(), new RpcLlmErrorHandler(), new RpcModelErrorHandler(),
          new RpcSessionErrorHandler(), new RpcAgentErrorHandler(), new RpcProviderErrorHandler(),
          new RpcFallbackErrorHandler()),
      Mappers.getMapper(RpcEnvelopeMapper.class));

  static Stream<Arguments> harnessErrors() {
    return Stream.of(
        Arguments.of(new LlmUnavailableException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434",
            new IllegalStateException("refused")), 500_001, "ollama serve"),
        Arguments.of(new LlmResponseException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC,
            "overloaded"),
            500_002, "Ошибка Claude API: overloaded"),
        Arguments.of(new LlmResponseException(ProviderId.OLLAMA, ProviderKind.OLLAMA,
            "gemma does not support tools"),
            500_002, "режим chat"),
        Arguments.of(new ModelNotFoundException(ProviderId.OLLAMA, ProviderKind.OLLAMA, "qwen9"),
            300_001, "ollama pull qwen9"),
        Arguments.of(new ThinkingNotSupportedException("gemma3"),
            300_002, "Режим размышлений недоступен"),
        Arguments.of(new SessionNotFoundException("0193"), 300_003, "Сессия не найдена"),
        Arguments.of(new AnswerNotFoundException(), 300_004, "Сохранять нечего"),
        Arguments.of(new ModelNotRunningException("4242"), 300_005, "PID 4242"),
        Arguments.of(new AgentLimitExceededException(
            AgentLimitExceededException.Limit.ITERATIONS, 25), 200_001, "продолжай"),
        Arguments.of(new ProviderUnavailableException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC),
            500_003, "ANTHROPIC_API_KEY"));
  }

  @ParameterizedTest
  @MethodSource("harnessErrors")
  void toError_WithHarnessException_UsesItsCodeAndRussianMessage(
      HarnessException error, int code, String fragment) {
    // Act
    RpcError rpcError = reporter.toError(error);

    // Assert
    assertThat(rpcError.code()).isEqualTo(code);
    assertThat(rpcError.message()).contains(fragment).doesNotContainPattern("(^|\\s)/[a-z]");
    assertThat(rpcError.data()).isNotNull();
    assertThat(rpcError.data().harnessCode()).isEqualTo(error.getCode());
  }

  @Test
  void toError_WithProtocolException_UsesProtocolCodeWithoutData() {
    // Act
    RpcError rpcError = reporter.toError(
        new RpcProtocolException(RpcProtocol.METHOD_NOT_FOUND, "Неизвестный метод: x", null));

    // Assert
    assertThat(rpcError.code()).isEqualTo(RpcProtocol.METHOD_NOT_FOUND);
    assertThat(rpcError.message()).isEqualTo("Неизвестный метод: x");
    assertThat(rpcError.data()).isNull();
  }

  @Test
  void toError_WithUnexpectedException_ReportsCode999999() {
    // Act
    RpcError rpcError = reporter.toError(new IllegalStateException("boom"));

    // Assert
    assertThat(rpcError.code()).isEqualTo(999_999);
    assertThat(rpcError.message()).startsWith("Непредвиденная ошибка: boom");
    assertThat(rpcError.data()).isNotNull();
    assertThat(rpcError.data().harnessCode()).isEqualTo("999999");
  }

  @Test
  void toError_WithUnhandledHarnessException_KeepsItsCodeAndMessage() {
    // Act
    RpcError rpcError = reporter.toError(new HarnessException("200002", "Ход уже выполняется"));

    // Assert
    assertThat(rpcError.code()).isEqualTo(200_002);
    assertThat(rpcError.message()).isEqualTo("Ход уже выполняется");
  }
}
