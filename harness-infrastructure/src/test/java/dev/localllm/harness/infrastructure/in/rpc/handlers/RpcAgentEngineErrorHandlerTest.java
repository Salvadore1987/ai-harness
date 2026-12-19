package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

import static org.assertj.core.api.Assertions.assertThat;

class RpcAgentEngineErrorHandlerTest {

  private static final ProviderId CLAUDE_CODE = ProviderId.of("claude-code");

  private final RpcAgentEngineErrorHandler handler = new RpcAgentEngineErrorHandler();

  @Test
  void supports_EngineErrors_TakesBothAndNothingElse() {
    // Arrange
    AgentEngineUnavailableException unavailable = new AgentEngineUnavailableException(
        CLAUDE_CODE, ProviderKind.CLAUDE_CODE, "claude is not found", null);
    AgentEngineFailedException failed = new AgentEngineFailedException(
        CLAUDE_CODE, ProviderKind.CLAUDE_CODE, "error_max_turns", null);
    LlmUnavailableException other = new LlmUnavailableException(
        ProviderId.OLLAMA, ProviderKind.OLLAMA, "http://localhost:11434", null);

    // Act & Assert
    assertThat(handler.supports(unavailable)).isTrue();
    assertThat(handler.supports(failed)).isTrue();
    assertThat(handler.supports(other)).isFalse();
  }

  @Test
  void describe_ClaudeCodeNotStarted_SaysWhatToCheck() {
    // Arrange
    AgentEngineUnavailableException error = new AgentEngineUnavailableException(
        CLAUDE_CODE, ProviderKind.CLAUDE_CODE, "claude is not found in PATH", null);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message)
        .startsWith("Claude Code (claude-code) не запустился: claude is not found in PATH")
        .contains("claude /login", "в настройках провайдера");
  }

  @Test
  void describe_ClaudeCodeTurnFailed_NamesClaudeCodeAndTheDetail() {
    // Arrange
    AgentEngineFailedException error = new AgentEngineFailedException(
        CLAUDE_CODE, ProviderKind.CLAUDE_CODE, "error_max_turns", null);

    // Act
    String message = handler.describe(error);

    // Assert
    assertThat(message)
        .isEqualTo("Claude Code (claude-code) завершил ход с ошибкой: error_max_turns");
  }
}
