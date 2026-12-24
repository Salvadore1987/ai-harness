package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.SaveAnswerCommand;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.dto.result.EngineUsageResult;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.RunningModelResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.dto.result.ToolCallResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.ContextUsageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.EngineUsageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.HistoryMessageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.RunningModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStateDto;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RpcMapperTest {

  private final RpcMapper mapper = Mappers.getMapper(RpcMapper.class);

  @Test
  void toSessionStateDto_WithStartedAgentSession_WritesLowerCaseWireNames() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", true, Path.of("/work/project"));
    state.applyProvider(new ProviderResult(ProviderId.ANTHROPIC, "claude-opus-5-5"));
    state.setMode(SessionMode.AUTO);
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
    assertThat(dto.mode()).isEqualTo("auto");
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

  @Test
  void toSessionListResult_StoredSession_WritesWireProviderAndIsoTime() {
    // Arrange
    SessionId id = SessionId.newId();
    SessionSummaryResult summary = new SessionSummaryResult(id, "Обзор ADR",
        ProviderId.ANTHROPIC, "claude-opus-5-5", Instant.parse("2026-10-29T10:00:00Z"), 4, null,
        null, null);

    // Act
    SessionListResult result = mapper.toSessionListResult(List.of(summary));

    // Assert
    assertThat(result.sessions()).singleElement().satisfies(dto -> {
      assertThat(dto.sessionId()).isEqualTo(id.toString());
      assertThat(dto.provider()).isEqualTo("anthropic");
      assertThat(dto.createdAt()).isEqualTo("2026-10-29T10:00:00Z");
      assertThat(dto.messageCount()).isEqualTo(4);
    });
  }

  @Test
  void toHistoryMessageDto_ToolResult_WritesSnakeCaseRoleAndKeepsCallLink() {
    // Arrange
    HistoryMessageResult message = new HistoryMessageResult(Role.TOOL_RESULT, "ok", List.of(),
        "call-1", "glob", true, null);

    // Act
    HistoryMessageDto dto = mapper.toHistoryMessageDto(message);

    // Assert
    assertThat(dto.role()).isEqualTo("tool_result");
    assertThat(dto.toolCalls()).isEmpty();
    assertThat(dto.toolCallId()).isEqualTo("call-1");
    assertThat(dto.toolName()).isEqualTo("glob");
    assertThat(dto.toolError()).isTrue();
    assertThat(dto.status()).isNull();
  }

  @Test
  void toHistoryMessageDto_AssistantWithCall_ConvertsToolCalls() {
    // Arrange
    HistoryMessageResult message = new HistoryMessageResult(Role.ASSISTANT, "",
        List.of(new ToolCallResult("call-1", "glob", "{\"pattern\":\"*.md\"}")), null, null,
        false, TurnStatus.CANCELLED);

    // Act
    HistoryMessageDto dto = mapper.toHistoryMessageDto(message);

    // Assert
    assertThat(dto.role()).isEqualTo("assistant");
    assertThat(dto.toolCalls()).singleElement().satisfies(call -> {
      assertThat(call.callId()).isEqualTo("call-1");
      assertThat(call.arguments()).isEqualTo("{\"pattern\":\"*.md\"}");
    });
    assertThat(dto.toolCallId()).isNull();
    assertThat(dto.status()).isEqualTo("cancelled");
  }

  @Test
  void toRunningModelDto_WithoutExpiry_LeavesItNull() {
    // Arrange
    RunningModelResult model = new RunningModelResult("qwen3.5:27b", 10L, 5L, null, null, null);

    // Act
    RunningModelDto dto = mapper.toRunningModelDto(model);

    // Assert
    assertThat(dto.expiresAt()).isNull();
    assertThat(dto.contextLength()).isNull();
    assertThat(dto.vramBytes()).isEqualTo(5L);
  }

  @Test
  void toSaveAnswerCommand_StartedSession_TakesSessionAndDirectory() {
    // Arrange
    SessionState state = new SessionState("qwen3:14b", false, Path.of("/work/project"));
    SessionId id = SessionId.newId();
    state.startNew(id);

    // Act
    SaveAnswerCommand command = mapper.toSaveAnswerCommand(state, "answer.md", true);

    // Assert
    assertThat(command.sessionId()).isEqualTo(id);
    assertThat(command.workingDirectory()).isEqualTo(Path.of("/work/project"));
    assertThat(command.path()).isEqualTo("answer.md");
    assertThat(command.skipCurrentTurn()).isTrue();
  }

  @Test
  void toProviderAndToMode_WireNames_IgnoreCase() {
    // Act & Assert
    assertThat(mapper.toProvider(" Anthropic ")).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(mapper.toMode("AGENT")).isEqualTo(SessionMode.AUTO);
  }

  @Test
  void toProvider_MalformedId_ThrowsInvalidParams() {
    // Act & Assert
    assertThatThrownBy(() -> mapper.toProvider("no such"))
        .isInstanceOfSatisfying(RpcProtocolException.class,
            error -> assertThat(error.getCode()).isEqualTo(RpcProtocol.INVALID_PARAMS));
  }

  @Test
  void toSessionId_TextThatIsNotUuid_ThrowsInvalidParams() {
    // Act & Assert
    assertThatThrownBy(() -> mapper.toSessionId("0193"))
        .isInstanceOfSatisfying(RpcProtocolException.class,
            error -> assertThat(error.getCode()).isEqualTo(RpcProtocol.INVALID_PARAMS));
  }

  @Test
  void toContextUsageDto_EngineReported_SendsItsModelWindowAndCost() {
    // Arrange
    ContextUsageResult usage = new ContextUsageResult(250_000, 1_000_000, 25, List.of(),
        List.of(), new EngineUsageResult("claude-opus-5-5", 1_000_000, 64_000, 0.42));

    // Act
    ContextUsageDto dto = mapper.toContextUsageDto(usage);

    // Assert
    assertThat(dto.usedTokens()).isEqualTo(250_000);
    assertThat(dto.engine())
        .isEqualTo(new EngineUsageDto("claude-opus-5-5", 1_000_000, 64_000, 0.42));
  }

  @Test
  void toContextUsageDto_Estimate_SendsNoEngine() {
    // Arrange
    ContextUsageResult usage = new ContextUsageResult(10, 1000, 1, List.of(), List.of(), null);

    // Act & Assert
    assertThat(mapper.toContextUsageDto(usage).engine()).isNull();
  }
}
