package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStateDto;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;

class RpcMapperTest {

  private final RpcMapper mapper = Mappers.getMapper(RpcMapper.class);

  @Test
  void toSessionStateDto_WithStartedAgentSession_WritesLowerCaseWireNames() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", true, Path.of("/work/project"));
    state.applyProvider(new ProviderResult(LlmProvider.ANTHROPIC, "claude-opus-5-5"));
    state.setMode(SessionMode.AGENT);
    SessionId id = SessionId.newId();
    state.startNew(id);

    // Act
    SessionStateDto dto = mapper.toSessionStateDto(state);

    // Assert
    assertThat(dto.sessionId()).isEqualTo(id.value().toString());
    assertThat(dto.title()).isNull();
    assertThat(dto.cwd()).isEqualTo(Path.of("/work/project").toString());
    assertThat(dto.provider()).isEqualTo("anthropic");
    assertThat(dto.model()).isEqualTo("claude-opus-5-5");
    assertThat(dto.mode()).isEqualTo("agent");
    assertThat(dto.thinkingEnabled()).isTrue();
  }

  @Test
  void toSessionStateDto_BeforeFirstSession_LeavesSessionIdNull() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, Path.of("/work/project"));

    // Act
    SessionStateDto dto = mapper.toSessionStateDto(state);

    // Assert
    assertThat(dto.sessionId()).isNull();
    assertThat(dto.provider()).isEqualTo("ollama");
    assertThat(dto.mode()).isEqualTo("chat");
  }
}
