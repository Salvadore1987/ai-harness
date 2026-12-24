package dev.localllm.harness.application.service;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.query.SubAgentHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;

import static org.assertj.core.api.Assertions.assertThat;

class GetSubAgentHistoryQueryServiceTest {

  private final SessionId chat = SessionId.newId();
  private final InMemorySubAgentRecordPort records = new InMemorySubAgentRecordPort();
  private final GetSubAgentHistoryQueryService service = new GetSubAgentHistoryQueryService(
      records, Mappers.getMapper(TurnApplicationMapper.class));

  @Test
  void execute_RecordedAgent_ReturnsItsMessagesWithoutSystemOnes() {
    // Arrange
    records.add(chat, "c1",
        new TranscriptEntry.Message(new ChatMessage(Role.SYSTEM, "summary")),
        new TranscriptEntry.Message(new ChatMessage(Role.USER, "Check")),
        new TranscriptEntry.Compaction("summary"),
        new TranscriptEntry.Message(new ChatMessage(Role.ASSISTANT, "Done")));

    // Act
    List<HistoryMessageResult> result = service.execute(new SubAgentHistoryCriteria(chat, "c1"));

    // Assert
    assertThat(result).extracting(HistoryMessageResult::content).containsExactly("Check", "Done");
  }

  @Test
  void execute_NoRecord_ReturnsNothing() {
    // Act
    List<HistoryMessageResult> result = service.execute(new SubAgentHistoryCriteria(chat, "c2"));

    // Assert
    assertThat(result).isEmpty();
  }
}
