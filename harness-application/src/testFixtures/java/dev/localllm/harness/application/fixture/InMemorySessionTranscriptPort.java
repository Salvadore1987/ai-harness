package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;

/**
 * Session transcripts in memory. A session without added entries reads the history of the
 * backing conversation as messages.
 */
public final class InMemorySessionTranscriptPort implements SessionTranscriptPort {

  private final InMemoryConversationPort conversation;
  private final Map<SessionId, List<TranscriptEntry>> entries = new HashMap<>();

  /**
   * Creates the port.
   *
   * @param conversation history used for sessions without added entries
   */
  public InMemorySessionTranscriptPort(InMemoryConversationPort conversation) {
    this.conversation = conversation;
  }

  @Override
  public List<TranscriptEntry> read(SessionId sessionId) {
    List<TranscriptEntry> added = entries.get(sessionId);
    if (added != null) {
      return List.copyOf(added);
    }
    return conversation.history(sessionId).stream()
        .map(message -> (TranscriptEntry) new TranscriptEntry.Message(message))
        .toList();
  }

  /**
   * Adds an entry to the transcript of a session.
   *
   * @param sessionId session to add to
   * @param entry entry to add
   */
  public void add(SessionId sessionId, TranscriptEntry entry) {
    entries.computeIfAbsent(sessionId, id -> new ArrayList<>()).add(entry);
  }
}
