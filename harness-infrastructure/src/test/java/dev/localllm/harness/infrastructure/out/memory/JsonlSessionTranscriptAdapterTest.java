package dev.localllm.harness.infrastructure.out.memory;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.memory.mapper.ChatMessageMemoryMapper;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlLineMapper;

import static org.assertj.core.api.Assertions.assertThat;

class JsonlSessionTranscriptAdapterTest {

  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");
  private static final ChatMessage QUESTION = new ChatMessage(Role.USER, "q1");
  private static final ToolCall READ = new ToolCall("c1", "read_file", "{\"path\":\"a.txt\"}");
  private static final ChatMessage CALL = ChatMessage.assistant("", List.of(READ));
  private static final ChatMessage RESULT =
      new ChatMessage(Role.TOOL_RESULT, "text", List.of(), "c1", "read_file");
  private static final ChatMessage ANSWER = new ChatMessage(Role.ASSISTANT, "a1");

  @TempDir
  private Path home;

  private final SessionId sessionId = SessionId.newId();

  @Test
  void read_SessionWithCompactionAndThinking_KeepsEveryMessageAndMovesThinkingBeforeAnswer() {
    // Arrange
    JsonlChatMemoryRepository repository = repository();
    ChatMemoryConversationAdapter conversation = conversation(repository);
    repository.writeMeta(new SessionInfo(sessionId, Path.of("/work"), LlmProvider.OLLAMA,
        "qwen3.5:27b", "q1", NOW, 0));
    conversation.append(sessionId, QUESTION);
    conversation.append(sessionId, CALL);
    conversation.recordThinking(sessionId, "read first");
    conversation.append(sessionId, RESULT);
    conversation.append(sessionId, ANSWER);
    conversation.recordThinking(sessionId, "done");
    conversation.compact(sessionId, "summary", 1);

    // Act
    List<TranscriptEntry> entries = adapter(repository).read(sessionId);

    // Assert
    assertThat(entries).containsExactly(
        new TranscriptEntry.Message(QUESTION),
        new TranscriptEntry.Thinking("read first"),
        new TranscriptEntry.Message(CALL),
        new TranscriptEntry.Message(RESULT),
        new TranscriptEntry.Thinking("done"),
        new TranscriptEntry.Message(ANSWER),
        new TranscriptEntry.Compaction("summary"));
    assertThat(conversation.history(sessionId)).hasSize(2);
  }

  @Test
  void read_UnknownSession_ReturnsEmpty() {
    // Act
    List<TranscriptEntry> entries = adapter(repository()).read(sessionId);

    // Assert
    assertThat(entries).isEmpty();
  }

  private JsonlSessionTranscriptAdapter adapter(JsonlChatMemoryRepository repository) {
    return new JsonlSessionTranscriptAdapter(repository,
        Mappers.getMapper(JsonlLineMapper.class), Mappers.getMapper(ChatMessageMemoryMapper.class));
  }

  private ChatMemoryConversationAdapter conversation(JsonlChatMemoryRepository repository) {
    return new ChatMemoryConversationAdapter(new TokenWindowChatMemory(repository), repository,
        Mappers.getMapper(ChatMessageMemoryMapper.class), TestProperties.create(home, true));
  }

  private JsonlChatMemoryRepository repository() {
    return new JsonlChatMemoryRepository(TestProperties.create(home, true),
        JsonMapper.builder().build(), Mappers.getMapper(JsonlLineMapper.class),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }
}
