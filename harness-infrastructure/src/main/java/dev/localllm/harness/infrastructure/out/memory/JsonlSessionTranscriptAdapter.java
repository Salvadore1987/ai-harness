package dev.localllm.harness.infrastructure.out.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlLine;
import dev.localllm.harness.infrastructure.out.memory.mapper.ChatMessageMemoryMapper;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlLineMapper;

/**
 * Reads the transcript of a session from its JSONL file, all lines in the order they were
 * written.
 *
 * <p>A reasoning line is written after the assistant message of its step; the transcript moves it
 * in front of that message, where the reasoning happened.
 */
@Component
public class JsonlSessionTranscriptAdapter implements SessionTranscriptPort {

  private final JsonlChatMemoryRepository repository;
  private final JsonlLineMapper lineMapper;
  private final ChatMessageMemoryMapper messageMapper;

  /**
   * Creates the adapter.
   *
   * @param repository JSONL storage
   * @param lineMapper restores Spring AI messages from lines
   * @param messageMapper converts Spring AI messages into core messages
   */
  public JsonlSessionTranscriptAdapter(JsonlChatMemoryRepository repository,
      JsonlLineMapper lineMapper, ChatMessageMemoryMapper messageMapper) {
    this.repository = repository;
    this.lineMapper = lineMapper;
    this.messageMapper = messageMapper;
  }

  @Override
  public List<TranscriptEntry> read(SessionId sessionId) {
    return read(sessionId.toString());
  }

  /**
   * Reads the entries of a file.
   *
   * @param conversationId id of a session or of the record of an agent
   * @return transcript entries, empty for an unknown id
   */
  List<TranscriptEntry> read(String conversationId) {
    List<TranscriptEntry> entries = new ArrayList<>();
    for (JsonlLine line : repository.readLines(conversationId)) {
      switch (line.type()) {
        case JsonlLine.MESSAGE -> entries.add(new TranscriptEntry.Message(
            messageMapper.toChatMessage(lineMapper.toMessage(line))));
        case JsonlLine.COMPACTION -> entries.add(new TranscriptEntry.Compaction(
            Objects.requireNonNullElse(line.summary(), "")));
        case JsonlLine.THINKING -> addThinking(entries,
            new TranscriptEntry.Thinking(Objects.requireNonNullElse(line.content(), "")));
        default -> {
          // metadata and lines of later formats are not part of the transcript
        }
      }
    }
    return entries;
  }

  private static void addThinking(
      List<TranscriptEntry> entries, TranscriptEntry.Thinking thinking) {
    if (!entries.isEmpty() && entries.getLast() instanceof TranscriptEntry.Message last
        && isAssistant(last.message())) {
      entries.add(entries.size() - 1, thinking);
      return;
    }
    entries.add(thinking);
  }

  private static boolean isAssistant(ChatMessage message) {
    return message.role() == Role.ASSISTANT;
  }
}
