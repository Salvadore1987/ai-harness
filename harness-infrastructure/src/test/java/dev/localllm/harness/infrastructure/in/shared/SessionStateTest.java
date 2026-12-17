package dev.localllm.harness.infrastructure.in.shared;

import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.SessionId;

import static org.assertj.core.api.Assertions.assertThat;

class SessionStateTest {

  private static final Path CWD = Path.of("/work/project");

  @Test
  void constructor_WithRelativeDirectory_StoresNormalizedAbsolutePath() {
    // Act
    SessionState state = new SessionState("qwen3:14b", true, Path.of("a/../b"));

    // Assert
    assertThat(state.getWorkingDirectory()).isEqualTo(Path.of("b").toAbsolutePath());
    assertThat(state.getSessionId()).isNull();
    assertThat(state.getMode()).isEqualTo(SessionMode.CHAT);
    assertThat(state.getProvider()).isEqualTo(LlmProvider.OLLAMA);
  }

  @Test
  void applyModel_WithoutThinkingSupport_DisablesThinkingAndReportsIt() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", true, CWD);
    ModelSummaryResult model =
        new ModelSummaryResult("gemma3", "4B", "Q4_K_M", false, false, null);

    // Act
    boolean disabled = state.applyModel(model);

    // Assert
    assertThat(disabled).isTrue();
    assertThat(state.isThinkingEnabled()).isFalse();
    assertThat(state.isToolsSupported()).isFalse();
    assertThat(state.getModel()).isEqualTo("gemma3");
  }

  @Test
  void resume_WithSessionOfOtherProvider_TakesItsIdTitleAndProvider() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);
    SessionId id = SessionId.newId();
    SessionSummaryResult resumed = new SessionSummaryResult(
        id, "Обзор ADR", LlmProvider.ANTHROPIC, "claude-opus-5-5", Instant.EPOCH, 4);

    // Act
    state.resume(resumed);

    // Assert
    assertThat(state.getSessionId()).isEqualTo(id);
    assertThat(state.getTitle()).isEqualTo("Обзор ADR");
    assertThat(state.getProvider()).isEqualTo(LlmProvider.ANTHROPIC);
  }

  @Test
  void applyProvider_WithSelectedProvider_SwitchesToItsDefaultModel() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);

    // Act
    state.applyProvider(new ProviderResult(LlmProvider.ANTHROPIC, "claude-opus-5-5"));

    // Assert
    assertThat(state.getProvider()).isEqualTo(LlmProvider.ANTHROPIC);
    assertThat(state.getModel()).isEqualTo("claude-opus-5-5");
  }
}
