package dev.localllm.harness.application.fixture;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Session switches kept in memory; counts the writes.
 */
public class InMemorySessionSettingsPort implements SessionSettingsPort {

  private final Map<SessionId, Boolean> memory = new HashMap<>();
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

  /**
   * Number of stored switches.
   *
   * @return writes so far
   */
  public int writes() {
    return writes;
  }
}
