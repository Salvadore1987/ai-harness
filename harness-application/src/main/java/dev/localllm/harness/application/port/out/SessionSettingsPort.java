package dev.localllm.harness.application.port.out;

import java.util.Optional;

import dev.localllm.harness.application.model.SessionId;

/**
 * Switches of a session that survive a restart.
 */
public interface SessionSettingsPort {

  /**
   * Reads the last stored memory switch of a session.
   *
   * @param sessionId session
   * @return the switch; empty if it was never stored
   */
  Optional<Boolean> memoryEnabled(SessionId sessionId);

  /**
   * Stores the memory switch of a session.
   *
   * @param sessionId session
   * @param enabled whether the session uses the long-term memory
   */
  void saveMemoryEnabled(SessionId sessionId, boolean enabled);

  /**
   * Reads the last stored autostart switch of the agents of a session.
   *
   * @param sessionId session
   * @return the switch; empty if it was never stored
   */
  Optional<Boolean> agentAutostart(SessionId sessionId);

  /**
   * Stores the autostart switch of the agents of a session.
   *
   * @param sessionId session
   * @param enabled whether agents the model chose start without a question
   */
  void saveAgentAutostart(SessionId sessionId, boolean enabled);
}
