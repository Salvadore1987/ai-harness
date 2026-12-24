package dev.localllm.harness.application.fixture;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Session switches kept in memory; counts the writes of the memory switch.
 */
public class InMemorySessionSettingsPort implements SessionSettingsPort, KnowledgeSettingsPort {

  private final Map<SessionId, Boolean> memory = new HashMap<>();
  private final Map<SessionId, Boolean> knowledge = new HashMap<>();
  private final Map<SessionId, Boolean> autostart = new HashMap<>();
  private int writes;

  @Override
  public Optional<Boolean> memoryEnabled(SessionId sessionId) {
    return Optional.ofNullable(memory.get(sessionId));
  }

  @Override
  public void saveMemoryEnabled(SessionId sessionId, boolean enabled) {
    memory.put(sessionId, enabled);
    writes++;
  }

  @Override
  public Optional<Boolean> agentAutostart(SessionId sessionId) {
    return Optional.ofNullable(autostart.get(sessionId));
  }

  @Override
  public void saveAgentAutostart(SessionId sessionId, boolean enabled) {
    autostart.put(sessionId, enabled);
  }

  @Override
  public Optional<Boolean> knowledgeEnabled(SessionId sessionId) {
    return Optional.ofNullable(knowledge.get(sessionId));
  }

  @Override
  public void saveKnowledgeEnabled(SessionId sessionId, boolean enabled) {
    knowledge.put(sessionId, enabled);
  }

  /**
   * Number of stored memory switches.
   *
   * @return writes so far
   */
  public int writes() {
    return writes;
  }
}
