package dev.localllm.harness.infrastructure.out.memory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.dto.command.PurgeSessionsCommand;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.service.PurgeSessionsService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.memory.mapper.ChatMessageMemoryMapper;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlLineMapper;

import static org.assertj.core.api.Assertions.assertThat;

class JsonlSubAgentRecordAdapterTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final Path CWD = Path.of("/work");
  private static final TranscriptEntry TASK = message(new ChatMessage(Role.USER, "Check"));
  private static final TranscriptEntry CALL = message(ChatMessage.assistant("",
      List.of(new ToolCall("r1", "read_file", "{\"path\":\"a.txt\"}"))));
  private static final TranscriptEntry RESULT = message(
      new ChatMessage(Role.TOOL_RESULT, "text", List.of(), "r1", "read_file"));
  private static final TranscriptEntry THINKING = new TranscriptEntry.Thinking("hm");
  private static final TranscriptEntry ANSWER = message(new ChatMessage(Role.ASSISTANT, "Done"));

  private static final String UNKNOWN_ROLE = "{\"type\":\"meta\",\"callId\":\"c1\"}\n"
      + "{\"type\":\"message\",\"role\":\"NOBODY\",\"content\":\"x\"}\n";

  @TempDir
  private Path home;

  private final SessionId chat = SessionId.newId();
  private JsonlSessionCatalogAdapter catalog;

  @BeforeEach
  void setUp() {
    catalog = new JsonlSessionCatalogAdapter(repository());
    catalog.register(info(chat));
  }

  @Test
  void read_RecordOfAnotherProcess_ReturnsItByTheCallAndKeepsItOutOfTheSessions()
      throws IOException {
    // Arrange
    String callId = "../../call:1";
    SessionId agent = record(callId, TASK, CALL, RESULT, ANSWER, THINKING,
        new TranscriptEntry.Compaction("summary"));
    record("other", TASK);

    // Act
    List<TranscriptEntry> entries = adapter(true).read(chat, callId);

    // Assert
    assertThat(entries).containsExactly(TASK, CALL, RESULT, THINKING, ANSWER,
        new TranscriptEntry.Compaction("summary"));
    assertThat(catalog.list(CWD)).extracting(SessionInfo::sessionId).containsExactly(chat);
    assertThat(folder().resolve(agent + ".jsonl")).exists();
    assertThat(files(folder())).hasSize(2);
  }

  @Test
  void read_CallIdUsedTwice_ReturnsTheLatestRecord() throws InterruptedException {
    // Arrange
    record("c1", TASK);
    // Ids of the same millisecond have no order.
    Thread.sleep(2);
    record("c1", ANSWER);

    // Act
    List<TranscriptEntry> entries = adapter(true).read(chat, "c1");

    // Assert
    assertThat(entries).containsExactly(ANSWER);
  }

  @Test
  void append_ThinkingIsNotPersisted_LeavesItOut() {
    // Arrange
    SessionId agent = SessionId.newId();
    JsonlSubAgentRecordAdapter adapter = adapter(false);
    adapter.start(chat, "c1", info(agent));

    // Act
    adapter.append(chat, agent, THINKING);
    adapter.append(chat, agent, ANSWER);

    // Assert
    assertThat(adapter.read(chat, "c1")).containsExactly(ANSWER);
  }

  @Test
  void read_NoRecord_ReturnsNothing() {
    // Act & Assert
    assertThat(adapter(true).read(chat, "c1")).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "{broken", UNKNOWN_ROLE})
  void read_DamagedRecord_ReturnsNothing(String content) throws IOException {
    // Arrange
    Files.createDirectories(folder());
    Files.writeString(folder().resolve(SessionId.newId() + ".jsonl"), content);

    // Act & Assert
    assertThat(adapter(true).read(chat, "c1")).isEmpty();
  }

  @Test
  void delete_Chat_DeletesItsRecords() {
    // Arrange
    record("c1", TASK);

    // Act
    catalog.delete(chat);

    // Assert
    assertThat(folder()).doesNotExist();
    assertThat(adapter(true).read(chat, "c1")).isEmpty();
  }

  @Test
  void purge_Directory_DeletesTheRecordsOfTheDeletedChatsOnly() throws IOException {
    // Arrange
    record("c1", TASK);
    SessionId current = SessionId.newId();
    catalog.register(info(current));
    SessionId agent = SessionId.newId();
    adapter(true).start(current, "c2", info(agent));
    adapter(true).append(current, agent, TASK);

    // Act
    new PurgeSessionsService(catalog, Mappers.getMapper(TurnApplicationMapper.class))
        .execute(new PurgeSessionsCommand(CWD, current));

    // Assert
    assertThat(files(folder().getParent())).extracting(path -> path.getFileName().toString())
        .containsExactlyInAnyOrder(current.toString(), current + ".jsonl");
    assertThat(adapter(true).read(current, "c2")).containsExactly(TASK);
  }

  private SessionId record(String callId, TranscriptEntry... entries) {
    SessionId agent = SessionId.newId();
    JsonlSubAgentRecordAdapter adapter = adapter(true);
    adapter.start(chat, callId, info(agent));
    for (TranscriptEntry entry : entries) {
      adapter.append(chat, agent, entry);
    }
    return agent;
  }

  private Path folder() {
    return TestProperties.create(home, true).sessionsDirectory().resolve(chat.toString());
  }

  private static List<Path> files(Path folder) throws IOException {
    try (Stream<Path> files = Files.list(folder)) {
      return files.toList();
    }
  }

  private static TranscriptEntry message(ChatMessage message) {
    return new TranscriptEntry.Message(message);
  }

  private static SessionInfo info(SessionId id) {
    return new SessionInfo(id, CWD, ProviderId.OLLAMA, "qwen3.5:27b", "t", NOW, 0);
  }

  private JsonlSubAgentRecordAdapter adapter(boolean persistThinking) {
    JsonlChatMemoryRepository repository = repository();
    ChatMessageMemoryMapper mapper = Mappers.getMapper(ChatMessageMemoryMapper.class);
    return new JsonlSubAgentRecordAdapter(repository,
        new JsonlSessionTranscriptAdapter(
            repository, Mappers.getMapper(JsonlLineMapper.class), mapper),
        mapper, TestProperties.create(home, persistThinking));
  }

  private JsonlChatMemoryRepository repository() {
    return new JsonlChatMemoryRepository(TestProperties.create(home, true),
        JsonMapper.builder().build(), Mappers.getMapper(JsonlLineMapper.class),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }
}
