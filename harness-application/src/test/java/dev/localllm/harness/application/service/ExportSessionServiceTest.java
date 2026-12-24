package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.ExportSessionCommand;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;
import dev.localllm.harness.application.exception.NothingToExportException;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryAnswerFilePort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.RecordingTranscriptRendererPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.SessionTranscript;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExportSessionServiceTest {

  private static final Path CWD = Path.of("/work/project");
  private static final Instant NOW = Instant.parse("2026-12-18T12:34:56Z");
  private static final ChatMessage QUESTION = new ChatMessage(Role.USER, "Что в build.gradle?");
  private static final ToolCall READ =
      new ToolCall("c1", "read_file", "{\"path\":\"build.gradle\"}");
  private static final ChatMessage CALL = ChatMessage.assistant("", List.of(READ));
  private static final ChatMessage RESULT =
      new ChatMessage(Role.TOOL_RESULT, "plugins {}", List.of(), "c1", "read_file");
  private static final ChatMessage REMARK = ChatMessage.assistant("Посмотрю", List.of(READ));
  private static final ChatMessage ANSWER = new ChatMessage(Role.ASSISTANT, "Плагины не заданы");

  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  private final InMemorySessionTranscriptPort transcripts =
      new InMemorySessionTranscriptPort(conversation);
  private final InMemorySubAgentRecordPort records = new InMemorySubAgentRecordPort();
  private final RecordingTranscriptRendererPort renderer = new RecordingTranscriptRendererPort();
  private final InMemoryAnswerFilePort files = new InMemoryAnswerFilePort();
  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final ExportSessionService service = new ExportSessionService(catalog, transcripts,
      records, renderer, files, memory.catalog(),
      Clock.fixed(NOW, ZoneOffset.UTC),
      Mappers.getMapper(TurnApplicationMapper.class));
  private final SessionId sessionId = SessionId.newId();
  private final SessionInfo session = new SessionInfo(sessionId, CWD, ProviderId.OLLAMA,
      "qwen3.5:27b", "Что в build.gradle?", Instant.parse("2026-12-18T10:00:00Z"), 4);

  @Test
  void execute_IncludeMemory_AddsMemoryTheSessionSees() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    MemoryEntry global = new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null,
        "Пишу на Java", NOW, NOW, null);
    MemoryEntry other = new MemoryEntry(MemoryId.newId(), MemoryScope.PROJECT,
        Path.of("/work/other"), "Чужой проект", NOW, NOW, null);
    memory.save(global);
    memory.save(other);

    // Act
    service.execute(new ExportSessionCommand(sessionId, null, false, true, true, false));

    // Assert
    assertThat(renderer.rendered().getFirst().memory()).containsExactly(global);
  }

  @Test
  void execute_WithoutIncludeMemory_AddsNoMemory() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    memory.save(new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null, "Факт", NOW, NOW,
        null));

    // Act
    service.execute(command(null, false, true));

    // Assert
    assertThat(renderer.rendered().getFirst().memory()).isEmpty();
  }

  @Test
  void execute_WithoutPath_ReturnsDocumentWithoutWritingFile() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    conversation.append(sessionId, ANSWER);

    // Act
    ExportedSessionResult result = service.execute(command(null, false, true));

    // Assert
    assertThat(result.markdown()).isEqualTo(RecordingTranscriptRendererPort.DOCUMENT);
    assertThat(result.file()).isNull();
    assertThat(files.files()).isEmpty();
    SessionTranscript transcript = renderer.rendered().getFirst();
    assertThat(transcript.session()).isEqualTo(session);
    assertThat(transcript.exportedAt()).isEqualTo(NOW);
    assertThat(transcript.entries()).containsExactly(
        new TranscriptEntry.Message(QUESTION), new TranscriptEntry.Message(ANSWER));
  }

  @Test
  void execute_RelativePath_WritesDocumentInSessionDirectory() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    conversation.append(sessionId, ANSWER);

    // Act
    ExportedSessionResult result = service.execute(command("docs/chat.md", false, true));

    // Assert
    assertThat(result.file()).isEqualTo(Path.of("/work/project/docs/chat.md"));
    assertThat(files.files()).containsExactlyEntriesOf(
        Map.of(Path.of("/work/project/docs/chat.md"), RecordingTranscriptRendererPort.DOCUMENT));
  }

  @Test
  void execute_EmptyPath_NamesFileByLocalTime() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    String stamp = LocalDateTime.ofInstant(NOW, ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));

    // Act
    ExportedSessionResult result = service.execute(command("", false, true));

    // Assert
    assertThat(result.file()).isEqualTo(CWD.resolve("session-" + stamp + ".md"));
  }

  @Test
  void execute_DirectoryPath_PutsGeneratedFileIntoIt() {
    // Arrange
    catalog.register(session);
    conversation.append(sessionId, QUESTION);
    files.withDirectory(Path.of("/tmp/exports"));

    // Act
    ExportedSessionResult result = service.execute(command("/tmp/exports", false, true));

    // Assert
    assertThat(result.file()).isNotNull();
    assertThat(result.file().getParent()).isEqualTo(Path.of("/tmp/exports"));
    assertThat(result.file().getFileName().toString()).startsWith("session-").endsWith(".md");
  }

  @Test
  void execute_DefaultOptions_DropsThinkingAndSystemMessagesKeepsToolsAndCompactions() {
    // Arrange
    catalog.register(session);
    transcripts.add(sessionId, new TranscriptEntry.Message(new ChatMessage(Role.SYSTEM, "s")));
    transcripts.add(sessionId, new TranscriptEntry.Message(QUESTION));
    transcripts.add(sessionId, new TranscriptEntry.Thinking("думаю"));
    transcripts.add(sessionId, new TranscriptEntry.Message(CALL));
    transcripts.add(sessionId, new TranscriptEntry.Message(RESULT));
    transcripts.add(sessionId, new TranscriptEntry.Compaction("сводка"));
    transcripts.add(sessionId, new TranscriptEntry.Message(ANSWER));

    // Act
    service.execute(command(null, false, true));

    // Assert
    assertThat(renderer.rendered().getFirst().entries()).containsExactly(
        new TranscriptEntry.Message(QUESTION),
        new TranscriptEntry.Message(CALL),
        new TranscriptEntry.Message(RESULT),
        new TranscriptEntry.Compaction("сводка"),
        new TranscriptEntry.Message(ANSWER));
  }

  @Test
  void execute_IncludeThinking_KeepsReasoning() {
    // Arrange
    catalog.register(session);
    transcripts.add(sessionId, new TranscriptEntry.Message(QUESTION));
    transcripts.add(sessionId, new TranscriptEntry.Thinking("думаю"));
    transcripts.add(sessionId, new TranscriptEntry.Message(ANSWER));

    // Act
    service.execute(command(null, true, true));

    // Assert
    assertThat(renderer.rendered().getFirst().entries())
        .contains(new TranscriptEntry.Thinking("думаю"));
  }

  @Test
  void execute_WithoutTools_DropsCallsAndResultsButKeepsRemarks() {
    // Arrange
    catalog.register(session);
    transcripts.add(sessionId, new TranscriptEntry.Message(QUESTION));
    transcripts.add(sessionId, new TranscriptEntry.Message(REMARK));
    transcripts.add(sessionId, new TranscriptEntry.Message(RESULT));
    transcripts.add(sessionId, new TranscriptEntry.Message(CALL));
    transcripts.add(sessionId, new TranscriptEntry.Message(RESULT));
    transcripts.add(sessionId, new TranscriptEntry.Message(ANSWER));

    // Act
    service.execute(command(null, false, false));

    // Assert
    assertThat(renderer.rendered().getFirst().entries()).containsExactly(
        new TranscriptEntry.Message(QUESTION),
        new TranscriptEntry.Message(new ChatMessage(Role.ASSISTANT, "Посмотрю")),
        new TranscriptEntry.Message(ANSWER));
  }

  @Test
  void execute_IncludeAgents_AddsTheirWorkWithNestedAgentsAndWithoutThinking() {
    // Arrange
    catalog.register(session);
    TranscriptEntry outer = agentCall("a1");
    TranscriptEntry nested = agentCall("a2");
    TranscriptEntry answer = new TranscriptEntry.Message(ANSWER);
    transcripts.add(sessionId, new TranscriptEntry.Message(QUESTION));
    transcripts.add(sessionId, outer);
    records.add(sessionId, "a1", nested, new TranscriptEntry.Thinking("думаю"));
    records.add(sessionId, "a2", answer);

    // Act
    service.execute(new ExportSessionCommand(sessionId, null, false, true, false, true));

    // Assert
    assertThat(renderer.rendered().getFirst().agents())
        .containsOnly(Map.entry("a1", List.of(nested)), Map.entry("a2", List.of(answer)));
  }

  @Test
  void execute_WithoutIncludeAgents_LeavesTheirWorkOut() {
    // Arrange
    catalog.register(session);
    transcripts.add(sessionId, agentCall("a1"));
    records.add(sessionId, "a1", new TranscriptEntry.Message(ANSWER));

    // Act
    service.execute(command(null, true, true));

    // Assert
    assertThat(renderer.rendered().getFirst().agents()).isEmpty();
  }

  private static TranscriptEntry agentCall(String id) {
    return new TranscriptEntry.Message(ChatMessage.assistant("", List.of(
        new ToolCall(id, "agent_run", "{\"agent\":\"reviewer\",\"task\":\"x\"}"))));
  }

  @Test
  void execute_UnknownSession_ThrowsNothingToExport() {
    // Act & Assert
    assertThatThrownBy(() -> service.execute(command(null, false, true)))
        .isInstanceOf(NothingToExportException.class)
        .hasMessageContaining(sessionId.toString());
    assertThat(renderer.rendered()).isEmpty();
  }

  @Test
  void execute_SessionWithoutMessages_ThrowsNothingToExport() {
    // Arrange
    catalog.register(session);
    transcripts.add(sessionId, new TranscriptEntry.Message(new ChatMessage(Role.SYSTEM, "s")));

    // Act & Assert
    assertThatThrownBy(() -> service.execute(command("chat.md", false, true)))
        .isInstanceOf(NothingToExportException.class);
    assertThat(files.files()).isEmpty();
  }

  private ExportSessionCommand command(String path, boolean thinking, boolean tools) {
    return new ExportSessionCommand(sessionId, path, thinking, tools, false, false);
  }
}
