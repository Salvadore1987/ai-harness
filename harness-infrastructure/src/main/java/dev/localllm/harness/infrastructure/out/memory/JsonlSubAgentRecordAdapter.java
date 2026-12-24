package dev.localllm.harness.infrastructure.out.memory;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.memory.mapper.ChatMessageMemoryMapper;

/**
 * Records of the agents in the folder of their chat, in the format of the session files.
 */
@Component
public class JsonlSubAgentRecordAdapter implements SubAgentRecordPort {

  private static final Logger log = LoggerFactory.getLogger(JsonlSubAgentRecordAdapter.class);

  private final JsonlChatMemoryRepository repository;
  private final JsonlSessionTranscriptAdapter transcripts;
  private final ChatMessageMemoryMapper mapper;
  private final boolean persistThinking;

  /**
   * Creates the adapter.
   *
   * @param repository JSONL storage
   * @param transcripts reads the entries of a file
   * @param mapper converts core messages into Spring AI messages
   * @param properties harness settings with the reasoning persistence flag
   */
  public JsonlSubAgentRecordAdapter(JsonlChatMemoryRepository repository,
      JsonlSessionTranscriptAdapter transcripts, ChatMessageMemoryMapper mapper,
      HarnessProperties properties) {
    this.repository = repository;
    this.transcripts = transcripts;
    this.mapper = mapper;
    this.persistThinking = properties.thinking().persist();
  }

  @Override
  public void start(SessionId chat, String callId, SessionInfo agent) {
    repository.startAgentRecord(chat.toString(), callId, agent);
  }

  @Override
  public void append(SessionId chat, SessionId agent, TranscriptEntry entry) {
    String id = JsonlChatMemoryRepository.agentRecord(chat.toString(), agent);
    switch (entry) {
      case TranscriptEntry.Message message ->
          repository.appendMessage(id, mapper.toSpringAiMessage(message.message()));
      // The record is never sent to a model, so nobody needs the number of replaced messages.
      case TranscriptEntry.Compaction compaction ->
          repository.appendCompaction(id, compaction.summary(), 0);
      case TranscriptEntry.Thinking thinking -> {
        if (persistThinking) {
          repository.appendThinking(id, thinking.content());
        }
      }
    }
  }

  @Override
  public List<TranscriptEntry> read(SessionId chat, String callId) {
    try {
      return repository.findAgentRecord(chat.toString(), callId)
          .map(transcripts::read).orElse(List.of());
    } catch (RuntimeException e) {
      log.error("The record of the agent call {} in session {} cannot be read", callId, chat, e);
      return List.of();
    }
  }
}
