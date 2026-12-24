package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.infrastructure.config.RpcConfig;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRequestedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.McpStatusParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnErrorParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolResultParams;
import dev.localllm.harness.infrastructure.out.mcp.McpServerState;
import dev.localllm.harness.infrastructure.out.mcp.McpServerStatus;

import static org.assertj.core.api.Assertions.assertThat;

class RpcNotificationMapperTest {

  private static final MemoryEntryResult MEMORY_ENTRY = new MemoryEntryResult(
      "01940000-0000-7000-8000-0000000000aa", "000000aa", MemoryScope.GLOBAL, null,
      "Отвечай кратко", Instant.parse("2026-12-18T10:00:00Z"),
      Instant.parse("2026-12-18T10:00:00Z"), null);

  private static final String TURN = "0193a5b2-0000-7000-8000-000000000000";

  private final RpcNotificationMapper mapper = Mappers.getMapper(RpcNotificationMapper.class);
  private final JsonMapper json = new RpcConfig().rpcJsonMapper();

  @Test
  void toTurnToolResult_SuccessfulEditFile_SplitsHeadlineAndDiff() {
    // Arrange
    ToolResult result = new ToolResult("call-1", "edit_file",
        "Edited src/A.java\n@@ -1 +1 @@\n-old\n+new", false, false, Duration.ofMillis(42));

    // Act
    TurnToolResultParams params = mapper.toTurnToolResult(TURN, result, null);

    // Assert
    assertThat(params.turnId()).isEqualTo(TURN);
    assertThat(params.name()).isEqualTo("edit_file");
    assertThat(params.ok()).isTrue();
    assertThat(params.output()).isEqualTo("Edited src/A.java");
    assertThat(params.diff()).isEqualTo("@@ -1 +1 @@\n-old\n+new");
    assertThat(params.durationMs()).isEqualTo(42L);
  }

  @Test
  void toTurnToolResult_FailedCall_KeepsOutputAndOmitsDiffOnTheWire() {
    // Arrange
    ToolResult result = new ToolResult("call-1", "edit_file", "old_string not found",
        true, true, Duration.ZERO);

    // Act
    JsonNode wire = json.valueToTree(mapper.toTurnToolResult(TURN, result, null));

    // Assert
    assertThat(wire.path("ok").asBoolean()).isFalse();
    assertThat(wire.path("truncated").asBoolean()).isTrue();
    assertThat(wire.path("output").asString()).isEqualTo("old_string not found");
    assertThat(wire.has("diff")).isFalse();
  }

  @Test
  void toApprovalRequested_CallOfAnAgent_NamesTheAgent() {
    // Arrange
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), Path.of("/work"),
        new ToolCall("c1", "write_file", "{}"), ApprovalReason.MODE, null,
        new SubAgentCall("b1", "a1", "coder"));

    // Act
    ApprovalRequestedParams params =
        mapper.toApprovalRequested(TURN, "q1", request, null);

    // Assert
    assertThat(params.name()).isEqualTo("write_file");
    assertThat(params.subagentId()).isEqualTo("b1");
    assertThat(params.parentSubagentId()).isEqualTo("a1");
    assertThat(params.agent()).isEqualTo("coder");
  }

  @Test
  void toTurnComplete_CancelledTurn_WritesLowerCaseStatusAndMillis() {
    // Arrange
    TurnResult result = new TurnResult("", TurnStatus.CANCELLED, 20, 3, Duration.ofSeconds(2));

    // Act
    TurnCompleteParams params = mapper.toTurnComplete(TURN, result);

    // Assert
    assertThat(params.status()).isEqualTo("cancelled");
    assertThat(params.promptTokens()).isEqualTo(20);
    assertThat(params.completionTokens()).isEqualTo(3);
    assertThat(params.durationMs()).isEqualTo(2000L);
  }

  @Test
  void toTurnError_ErrorObject_TakesCodeAndMessage() {
    // Act
    TurnErrorParams params =
        mapper.toTurnError(TURN, new RpcError(500_001, "Ollama недоступна", null));

    // Assert
    assertThat(params.code()).isEqualTo(500_001);
    assertThat(params.message()).isEqualTo("Ollama недоступна");
  }

  @Test
  void toMcpStatus_ConnectingServer_OmitsAbsentToolsAndError() {
    // Arrange
    McpServerStatus status = new McpServerStatus("fs", McpServerState.CONNECTING, null, null);

    // Act
    McpStatusParams params = mapper.toMcpStatus(status);
    JsonNode wire = json.valueToTree(params);

    // Assert
    assertThat(params.state()).isEqualTo("connecting");
    assertThat(wire.has("tools")).isFalse();
    assertThat(wire.has("error")).isFalse();
  }

  @Test
  void toMcpStatus_ConnectedServer_KeepsToolCount() {
    // Act
    McpStatusParams params =
        mapper.toMcpStatus(new McpServerStatus("fs", McpServerState.CONNECTED, 3, null));

    // Assert
    assertThat(params.state()).isEqualTo("connected");
    assertThat(params.tools()).isEqualTo(3);
  }

  @Test
  void toMemoryChanged_GlobalEntry_WritesActionAndNullProject() {
    // Arrange
    MemoryChangeResult change = new MemoryChangeResult(MemoryChangeAction.SAVED, MEMORY_ENTRY);

    // Act
    JsonNode wire = json.valueToTree(mapper.toMemoryChanged(change));

    // Assert
    assertThat(wire.path("action").asString()).isEqualTo("saved");
    assertThat(wire.path("entry").path("shortId").asString()).isEqualTo("000000aa");
    assertThat(wire.path("entry").path("scope").asString()).isEqualTo("global");
    assertThat(wire.path("entry").path("project").isNull()).isTrue();
    assertThat(wire.path("entry").path("createdAt").asString())
        .isEqualTo("2026-12-18T10:00:00Z");
  }
}
