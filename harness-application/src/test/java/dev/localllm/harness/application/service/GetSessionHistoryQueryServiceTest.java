package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.query.SessionHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.dto.result.ToolCallResult;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetSessionHistoryQueryServiceTest {

  private static final Path CWD = Path.of("/work/project");

  private final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final GetSessionHistoryQueryService service = new GetSessionHistoryQueryService(
      catalog, conversation, Mappers.getMapper(TurnApplicationMapper.class));

  @Test
  void execute_StoredAgentTurn_ReturnsMessagesWithToolCallsInOrder() {
    // Arrange
    SessionId id = register();
    ToolCall call = new ToolCall("call-1", "read_file", "{\"path\":\"README.md\"}");
    conversation.append(id, new ChatMessage(Role.USER, "Прочитай README"));
    conversation.append(id, ChatMessage.assistant("", List.of(call)));
    conversation.append(id,
        new ChatMessage(Role.TOOL_RESULT, "# Harness", List.of(), "call-1", "read_file"));
    conversation.append(id, ChatMessage.assistant("Это README", List.of()));

    // Act
    List<HistoryMessageResult> result = service.execute(new SessionHistoryCriteria(id));

    // Assert
    assertThat(result).extracting(HistoryMessageResult::role)
        .containsExactly(Role.USER, Role.ASSISTANT, Role.TOOL_RESULT, Role.ASSISTANT);
    assertThat(result.get(1).toolCalls()).containsExactly(
        new ToolCallResult("call-1", "read_file", "{\"path\":\"README.md\"}"));
    assertThat(result.get(2).toolCallId()).isEqualTo("call-1");
    assertThat(result.get(2).toolName()).isEqualTo("read_file");
    assertThat(result.get(3).content()).isEqualTo("Это README");
  }

  @Test
  void execute_CancelledTurn_ReportsTheStatusAndTheFailedToolWithoutTheMarker() {
    // Arrange
    SessionId id = register();
    ToolCall call = new ToolCall("call-1", "run_command", "{\"command\":\"sleep 60\"}");
    conversation.append(id, new ChatMessage(Role.USER, "Подожди минуту"));
    conversation.append(id, ChatMessage.assistant("", List.of(call)));
    conversation.append(id, ChatMessage.toolResult(new ToolResult("call-1", "run_command",
        "exit code: 130", true, false, Duration.ZERO)));
    conversation.append(id, ChatMessage.assistant(new ChatCompletion("Жду", TurnStatus.CANCELLED,
        TokenUsage.EMPTY, Duration.ZERO).historyContent(), List.of()));
    conversation.append(id, ChatMessage.assistant("Готово", List.of()));

    // Act
    List<HistoryMessageResult> result = service.execute(new SessionHistoryCriteria(id));

    // Assert
    assertThat(result.get(1).status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(result.get(2).toolError()).isTrue();
    assertThat(result.get(2).status()).isNull();
    assertThat(result.get(3).status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(result.get(3).content()).isEqualTo("Жду");
    assertThat(result.get(4).status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(result.get(4).content()).isEqualTo("Готово");
  }

  @Test
  void execute_CompactedSession_HidesSummarySystemMessage() {
    // Arrange
    SessionId id = register();
    conversation.append(id, new ChatMessage(Role.USER, "старый вопрос"));
    conversation.append(id, new ChatMessage(Role.USER, "новый вопрос"));
    conversation.compact(id, "Сводка разговора", 1);

    // Act
    List<HistoryMessageResult> result = service.execute(new SessionHistoryCriteria(id));

    // Assert
    assertThat(result).extracting(HistoryMessageResult::content).containsExactly("новый вопрос");
  }

  @Test
  void execute_UnknownSession_ThrowsSessionNotFound() {
    // Arrange
    SessionId unknown = SessionId.newId();
    SessionHistoryCriteria criteria = new SessionHistoryCriteria(unknown);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(criteria))
        .isInstanceOf(SessionNotFoundException.class)
        .hasMessageContaining(unknown.toString());
  }

  private SessionId register() {
    SessionId id = SessionId.newId();
    catalog.register(new SessionInfo(id, CWD, ProviderId.OLLAMA, "qwen3.5:27b", "title",
        Instant.parse("2026-10-29T10:00:00Z"), 0));
    return id;
  }
}
