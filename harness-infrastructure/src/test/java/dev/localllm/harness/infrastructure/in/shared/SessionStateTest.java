package dev.localllm.harness.infrastructure.in.shared;

import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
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
    assertThat(state.getProvider()).isEqualTo(ProviderId.OLLAMA);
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
        id, "Обзор ADR", ProviderId.ANTHROPIC, "claude-opus-5-5", Instant.EPOCH, 4,
        null, null, null);

    // Act
    state.resume(resumed);

    // Assert
    assertThat(state.getSessionId()).isEqualTo(id);
    assertThat(state.getTitle()).isEqualTo("Обзор ADR");
    assertThat(state.getProvider()).isEqualTo(ProviderId.ANTHROPIC);
  }

  @Test
  void applyProvider_WithSelectedProvider_SwitchesToItsDefaultModel() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);

    // Act
    state.applyProvider(new ProviderResult(ProviderId.ANTHROPIC, "claude-opus-5-5"));

    // Assert
    assertThat(state.getProvider()).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(state.getModel()).isEqualTo("claude-opus-5-5");
  }

  @Test
  void copyIn_OtherDirectory_KeepsSettingsWithoutSessionAndStaysIndependent() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", true, CWD);
    state.applyProvider(new ProviderResult(ProviderId.ANTHROPIC, "claude-opus-5-5"));
    state.setMode(SessionMode.AUTO);
    state.startNew(SessionId.newId());

    // Act
    SessionState copy = state.copyIn(Path.of("/work/other"));
    copy.setMode(SessionMode.CHAT);

    // Assert
    assertThat(copy.getWorkingDirectory()).isEqualTo(Path.of("/work/other"));
    assertThat(copy.getSessionId()).isNull();
    assertThat(copy.getProvider()).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(copy.getModel()).isEqualTo("claude-opus-5-5");
    assertThat(copy.isThinkingEnabled()).isTrue();
    assertThat(state.getMode()).isEqualTo(SessionMode.AUTO);
  }

  @Test
  void copy_StartedSession_KeepsSessionAndDirectory() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);
    SessionId id = SessionId.newId();
    state.startNew(id);

    // Act
    SessionState copy = state.copy();

    // Assert
    assertThat(copy.getSessionId()).isEqualTo(id);
    assertThat(copy.getWorkingDirectory()).isEqualTo(CWD);
  }

  @Test
  void resume_SessionWithoutStoredMemorySwitch_TakesGlobalDefault() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);
    state.setMemoryDefault(false);
    state.setMemoryEnabled(true);

    // Act
    state.resume(new SessionSummaryResult(
        SessionId.newId(), "Старая", ProviderId.OLLAMA, "qwen3:14b", Instant.EPOCH, 2,
        null, null, null));

    // Assert
    assertThat(state.isMemoryEnabled()).isFalse();
  }

  @Test
  void resume_SessionWithStoredMemorySwitch_TakesIt() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);

    // Act
    state.resume(new SessionSummaryResult(
        SessionId.newId(), "Без памяти", ProviderId.OLLAMA, "qwen3:14b", Instant.EPOCH, 2,
        false, null, null));

    // Assert
    assertThat(state.isMemoryEnabled()).isFalse();
  }

  @Test
  void startNew_AfterMemorySwitchedOff_ReturnsToDefault() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);
    state.setMemoryEnabled(false);

    // Act
    state.startNew(SessionId.newId());

    // Assert
    assertThat(state.isMemoryEnabled()).isTrue();
  }

  @Test
  void agentAutostart_OfTheSession_IsStoredWithItAndReturnsToTheDefaultInANewOne() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, CWD);

    // Act
    state.resume(new SessionSummaryResult(SessionId.newId(), "Агенты", ProviderId.OLLAMA,
        "qwen3:14b", Instant.EPOCH, 2, null, null, true));
    boolean resumed = state.isAgentAutostart();
    boolean copied = state.copyIn(CWD).isAgentAutostart();
    state.startNew(SessionId.newId());

    // Assert
    assertThat(resumed).isTrue();
    assertThat(copied).isTrue();
    assertThat(state.isAgentAutostart()).isFalse();
  }
}
