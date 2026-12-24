package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;

/**
 * Records of agents kept in memory.
 */
public final class InMemorySubAgentRecordPort implements SubAgentRecordPort {

  private final Map<String, SessionId> agents = new HashMap<>();
  private final Map<SessionId, List<TranscriptEntry>> entries = new HashMap<>();

  @Override
  public synchronized void start(SessionId chat, String callId, SessionInfo agent) {
    agents.put(chat + "/" + callId, agent.sessionId());
    entries.put(agent.sessionId(), new ArrayList<>());
  }

  @Override
  public synchronized void append(SessionId chat, SessionId agent, TranscriptEntry entry) {
    entries.computeIfAbsent(agent, id -> new ArrayList<>()).add(entry);
  }

  @Override
  public synchronized List<TranscriptEntry> read(SessionId chat, String callId) {
    return List.copyOf(entries.getOrDefault(agents.get(chat + "/" + callId), List.of()));
  }

  /**
   * Stores a finished record.
   *
   * @param chat chat of the record
   * @param callId id of the call
   * @param work what the agent did
   */
  public synchronized void add(SessionId chat, String callId, TranscriptEntry... work) {
    SessionId agent = SessionId.newId();
    agents.put(chat + "/" + callId, agent);
    entries.put(agent, new ArrayList<>(List.of(work)));
  }
}
