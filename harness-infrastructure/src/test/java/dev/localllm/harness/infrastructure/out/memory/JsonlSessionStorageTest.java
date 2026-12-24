package dev.localllm.harness.infrastructure.out.memory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.memory.mapper.ChatMessageMemoryMapper;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlLineMapper;

import static org.assertj.core.api.Assertions.assertThat;

class JsonlSessionStorageTest {

  private static final Instant NOW = Instant.parse("2026-10-29T10:00:00Z");

  @TempDir
  private Path home;

  private final SessionId sessionId = SessionId.newId();
  private JsonlChatMemoryRepository repository;
  private TokenWindowChatMemory memory;

  @BeforeEach
  void setUp() {
    repository = repository(false);
    memory = new TokenWindowChatMemory(repository);
  }

  @Test
  void saveAll_WithGrowingHistory_AppendsOnlyNewLines() throws IOException {
    // Arrange
    repository.saveAll(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1")));

    // Act
    repository.saveAll(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1"),
        new UserMessage("q2")));

    // Assert
    assertThat(fileLines()).hasSize(3);
    assertThat(repository.findByConversationId(id())).extracting(Message::getText)
        .containsExactly("q1", "a1", "q2");
  }

  @Test
  void saveAll_WithDifferentHistory_RewritesFileKeepingMetadata() throws IOException {
    // Arrange
    repository.writeMeta(info());
    repository.saveAll(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1")));

    // Act
    repository.saveAll(id(), List.of(new UserMessage("other")));

    // Assert
    assertThat(fileLines()).hasSize(2).first().asString().contains("\"type\":\"meta\"");
    assertThat(repository.findByConversationId(id())).extracting(Message::getText)
        .containsExactly("other");
  }

  @Test
  void settings_SavedTwice_LastValueWinsAndMessagesStayIntact() {
    // Arrange
    JsonlSessionSettingsAdapter settings = new JsonlSessionSettingsAdapter(repository);
    repository.writeMeta(info());
    repository.saveAll(id(), List.of(new UserMessage("q1")));
    settings.saveMemoryEnabled(sessionId, true);

    // Act
    settings.saveMemoryEnabled(sessionId, false);

    // Assert
    assertThat(settings.memoryEnabled(sessionId)).contains(false);
    assertThat(repository.findByConversationId(id())).extracting(Message::getText)
        .containsExactly("q1");
  }

  @Test
  void settings_OfSessionWithoutThem_AreEmpty() {
    // Arrange
    repository.saveAll(id(), List.of(new UserMessage("q1")));

    // Act
    Optional<Boolean> memoryEnabled =
        new JsonlSessionSettingsAdapter(repository).memoryEnabled(sessionId);

    // Assert
    assertThat(memoryEnabled).isEmpty();
  }

  @Test
  void saveAll_WithDifferentHistory_KeepsLastSettingsLine() throws IOException {
    // Arrange
    JsonlSessionSettingsAdapter settings = new JsonlSessionSettingsAdapter(repository);
    repository.writeMeta(info());
    repository.saveAll(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1")));
    settings.saveMemoryEnabled(sessionId, false);
    settings.saveAgentAutostart(sessionId, true);
    settings.saveKnowledgeEnabled(sessionId, true);

    // Act
    repository.saveAll(id(), List.of(new UserMessage("other")));

    // Assert
    assertThat(fileLines()).hasSize(3);
    assertThat(settings.memoryEnabled(sessionId)).contains(false);
    assertThat(settings.knowledgeEnabled(sessionId)).contains(true);
    assertThat(settings.agentAutostart(sessionId)).contains(true);
  }

  @Test
  void findByConversationId_WithCorruptedLine_SkipsIt() throws IOException {
    // Arrange
    repository.saveAll(id(), List.of(new UserMessage("q1")));
    Files.writeString(file(), "{not json\n", StandardCharsets.UTF_8,
        StandardOpenOption.APPEND);
    repository.saveAll(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1")));

    // Act
    List<Message> messages = repository.findByConversationId(id());

    // Assert
    assertThat(messages).extracting(Message::getText).containsExactly("q1", "a1");
  }

  @Test
  void readSession_AfterTurns_ReturnsMetadataWithMessageCount() {
    // Arrange
    repository.writeMeta(info());
    memory.add(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1")));

    // Act & Assert
    assertThat(repository.readSession(id())).contains(
        new SessionInfo(sessionId, Path.of("/work/project"), ProviderId.OLLAMA, "qwen3.5:27b",
            "Explain", NOW, 2));
  }

  @Test
  void readSession_OfAnthropicSession_RestoresItsProvider() throws IOException {
    // Arrange
    repository.writeMeta(new SessionInfo(sessionId, Path.of("/work/project"),
        ProviderId.ANTHROPIC, "claude-opus-5-5", "Explain", NOW, 0));

    // Act & Assert
    assertThat(Files.readString(file())).contains("\"provider\":\"anthropic\"");
    assertThat(repository.readSession(id())).map(SessionInfo::provider)
        .contains(ProviderId.ANTHROPIC);
  }

  @Test
  void readSession_OfFileWithoutProvider_TreatsItAsOllama() throws IOException {
    // Arrange
    Files.createDirectories(file().getParent());
    Files.writeString(file(), "{\"type\":\"meta\",\"sessionId\":\"" + id()
        + "\",\"cwd\":\"/work/project\",\"model\":\"qwen3.5:27b\",\"title\":\"Old\","
        + "\"createdAt\":\"2026-10-29T10:00:00Z\"}\n", StandardCharsets.UTF_8);

    // Act & Assert
    assertThat(repository.readSession(id())).map(SessionInfo::provider)
        .contains(ProviderId.OLLAMA);
  }

  @Test
  void readSession_OfOlderVersionWithUpperCaseProvider_ReadsProviderAndStateAsIds()
      throws IOException {
    // Arrange
    Files.createDirectories(file().getParent());
    Files.writeString(file(), "{\"type\":\"meta\",\"sessionId\":\"" + id()
        + "\",\"cwd\":\"/work/project\",\"provider\":\"ANTHROPIC\","
        + "\"model\":\"claude-opus-5-5\",\"title\":\"Old\","
        + "\"createdAt\":\"2026-10-29T10:00:00Z\"}\n"
        + "{\"type\":\"message\",\"role\":\"USER\",\"content\":\"q\","
        + "\"createdAt\":\"2026-10-29T10:00:00Z\"}\n"
        + "{\"type\":\"message\",\"role\":\"ASSISTANT\",\"content\":\"a\","
        + "\"providerState\":{\"provider\":\"ANTHROPIC\",\"data\":\"{}\"},"
        + "\"createdAt\":\"2026-10-29T10:00:00Z\"}\n", StandardCharsets.UTF_8);

    // Act
    Optional<SessionInfo> session = repository.readSession(id());
    List<ChatMessage> history = adapter().history(sessionId);

    // Assert
    assertThat(session).map(SessionInfo::provider).contains(ProviderId.ANTHROPIC);
    assertThat(history).last().extracting(ChatMessage::providerState)
        .isEqualTo(new ProviderState(ProviderId.ANTHROPIC, "{}"));
  }

  @Test
  void get_AfterCompaction_ReturnsSummaryAndKeptMessages() {
    // Arrange
    memory.add(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1"),
        new UserMessage("q2"), new AssistantMessage("a2")));

    // Act
    memory.compact(id(), "summary", 2);
    memory.add(id(), List.of(new UserMessage("q3")));

    // Assert
    assertThat(memory.get(id())).extracting(Message::getText)
        .containsExactly("summary", "q2", "a2", "q3");
    assertThat(repository.findByConversationId(id())).hasSize(5);
  }

  @Test
  void compact_WithoutSummary_DropsOlderMessagesAndNeverRestoresThem() {
    // Arrange
    memory.add(id(), List.of(new UserMessage("q1"), new AssistantMessage("a1"),
        new UserMessage("q2"), new AssistantMessage("a2")));
    memory.compact(id(), "", 2);

    // Act
    memory.compact(id(), "", 4);

    // Assert
    assertThat(memory.get(id())).extracting(Message::getText).containsExactly("q2", "a2");
  }

  @Test
  void conversationAdapter_RoundTripsCoreMessagesAndPersistsThinkingOnlyWhenEnabled()
      throws IOException {
    // Arrange
    JsonlChatMemoryRepository persisting = repository(true);
    ChatMemoryConversationAdapter adapter = new ChatMemoryConversationAdapter(
        new TokenWindowChatMemory(persisting), persisting,
        Mappers.getMapper(ChatMessageMemoryMapper.class),
        TestProperties.create(home, true));

    // Act
    adapter.append(sessionId, new ChatMessage(Role.USER, "hi"));
    adapter.append(sessionId, new ChatMessage(Role.ASSISTANT, "hello"));
    adapter.recordThinking(sessionId, "reasoning");

    // Assert
    assertThat(adapter.history(sessionId)).containsExactly(
        new ChatMessage(Role.USER, "hi"), new ChatMessage(Role.ASSISTANT, "hello"));
    assertThat(fileLines()).anyMatch(line -> line.contains("\"type\":\"thinking\""));
  }

  @Test
  void conversationAdapter_WithToolCallsAndResults_StoresAndRestoresThem() throws IOException {
    // Arrange
    ChatMemoryConversationAdapter adapter = adapter();
    ToolCall call = new ToolCall("call_1", "read_file", "{\"path\":\"Calc.java\"}");
    ChatMessage assistant = ChatMessage.assistant("Let me read it", List.of(call));
    ChatMessage result = ChatMessage.toolResult(new ToolResult("call_1", "read_file",
        "1\tclass Calc {}", false, false, Duration.ZERO));

    // Act
    adapter.append(sessionId, new ChatMessage(Role.USER, "what is Calc?"));
    adapter.append(sessionId, assistant);
    adapter.append(sessionId, result);

    // Assert
    assertThat(adapter().history(sessionId)).containsExactly(
        new ChatMessage(Role.USER, "what is Calc?"), assistant, result);
    assertThat(fileLines()).hasSize(3);
    assertThat(fileLines().get(1)).contains(
        "\"toolCalls\":[{\"id\":\"call_1\",\"name\":\"read_file\","
            + "\"argsJson\":\"{\\\"path\\\":\\\"Calc.java\\\"}\"}]");
    assertThat(fileLines().get(2)).contains("\"role\":\"TOOL_RESULT\"",
        "\"callId\":\"call_1\"", "\"toolName\":\"read_file\"");
  }

  @Test
  void conversationAdapter_FailedToolResult_KeepsTheErrorInTheFile() throws IOException {
    // Arrange
    ChatMemoryConversationAdapter adapter = adapter();
    ChatMessage failed = ChatMessage.toolResult(new ToolResult("call_1", "run_command",
        "exit code: 130", true, false, Duration.ZERO));
    ChatMessage worked = ChatMessage.toolResult(new ToolResult("call_2", "read_file",
        "1\tclass Calc {}", false, false, Duration.ZERO));

    // Act
    adapter.append(sessionId, failed);
    adapter.append(sessionId, worked);
    List<ChatMessage> restored = Mappers.getMapper(ChatMessageMemoryMapper.class)
        .toChatMessages(repository(false).findByConversationId(id()));

    // Assert
    assertThat(restored).containsExactly(failed, worked);
    assertThat(restored.getFirst().toolError()).isTrue();
    assertThat(fileLines().get(0)).contains("\"toolError\":true");
    assertThat(fileLines().get(1)).doesNotContain("toolError");
  }

  @Test
  void conversationAdapter_WithProviderState_StoresItAndKeepsItAfterCompaction()
      throws IOException {
    // Arrange
    ChatMemoryConversationAdapter adapter = adapter();
    ProviderState state = new ProviderState(ProviderId.ANTHROPIC, "{\"prefix\":\"abc\"}");
    ChatMessage answer = ChatMessage.assistant("Done", List.of(), state);
    adapter.append(sessionId, new ChatMessage(Role.USER, "first"));
    adapter.append(sessionId, new ChatMessage(Role.ASSISTANT, "old"));
    adapter.append(sessionId, new ChatMessage(Role.USER, "second"));
    adapter.append(sessionId, answer);

    // Act
    adapter.compact(sessionId, "summary", 2);

    // Assert
    assertThat(adapter().history(sessionId)).containsExactly(
        new ChatMessage(Role.SYSTEM, "summary"), new ChatMessage(Role.USER, "second"), answer);
    assertThat(fileLines().get(3)).contains(
        "\"providerState\":{\"provider\":\"anthropic\",\"data\":\"{\\\"prefix\\\":\\\"abc\\\"}\"}");
    assertThat(fileLines().get(1)).doesNotContain("providerState");
  }

  @Test
  void saveAll_WithDifferentToolResults_DetectsChangedPrefix() throws IOException {
    // Arrange
    ChatMemoryConversationAdapter adapter = adapter();
    adapter.append(sessionId, ChatMessage.toolResult(
        new ToolResult("c1", "glob", "first", false, false, Duration.ZERO)));
    ChatMessageMemoryMapper mapper = Mappers.getMapper(ChatMessageMemoryMapper.class);

    // Act
    repository.saveAll(id(), List.of(mapper.toSpringAiMessage(ChatMessage.toolResult(
        new ToolResult("c1", "glob", "second", false, false, Duration.ZERO)))));

    // Assert
    assertThat(adapter.history(sessionId)).extracting(ChatMessage::content)
        .containsExactly("second");
    assertThat(fileLines()).hasSize(1);
  }

  @Test
  void catalog_ListsSessionsOfDirectoryNewestFirst() {
    // Arrange
    JsonlSessionCatalogAdapter catalog = new JsonlSessionCatalogAdapter(repository);
    SessionId newer = SessionId.newId();
    catalog.register(info());
    catalog.register(new SessionInfo(newer, Path.of("/work/project"), ProviderId.OLLAMA,
        "qwen3.5:27b", "Newer", NOW.plusSeconds(60), 0));
    catalog.register(new SessionInfo(SessionId.newId(), Path.of("/work/other"), ProviderId.OLLAMA,
        "qwen3.5:27b", "Elsewhere", NOW, 0));

    // Act
    List<SessionInfo> sessions = catalog.list(Path.of("/work/project"));

    // Assert
    assertThat(sessions).extracting(SessionInfo::title).containsExactly("Newer", "Explain");
    assertThat(catalog.find(newer)).isPresent();
  }

  @Test
  void catalog_Delete_RemovesSessionFile() {
    // Arrange
    JsonlSessionCatalogAdapter catalog = new JsonlSessionCatalogAdapter(repository);
    catalog.register(info());
    repository.saveAll(id(), List.of(new UserMessage("q1")));

    // Act
    catalog.delete(sessionId);

    // Assert
    assertThat(file()).doesNotExist();
    assertThat(catalog.find(sessionId)).isEmpty();
  }

  private ChatMemoryConversationAdapter adapter() {
    return new ChatMemoryConversationAdapter(memory, repository,
        Mappers.getMapper(ChatMessageMemoryMapper.class),
        TestProperties.create(home, false));
  }

  private JsonlChatMemoryRepository repository(boolean persistThinking) {
    HarnessProperties properties =
        TestProperties.create(home, persistThinking);
    return new JsonlChatMemoryRepository(properties, JsonMapper.builder().build(),
        Mappers.getMapper(JsonlLineMapper.class), Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private SessionInfo info() {
    return new SessionInfo(
        sessionId, Path.of("/work/project"), ProviderId.OLLAMA, "qwen3.5:27b", "Explain", NOW, 0);
  }

  private String id() {
    return sessionId.toString();
  }

  private Path file() {
    return home.resolve("sessions").resolve(id() + ".jsonl");
  }

  private List<String> fileLines() throws IOException {
    return Files.readAllLines(file(), StandardCharsets.UTF_8);
  }
}
