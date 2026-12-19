package dev.localllm.harness.application.port.out;

import java.util.Optional;

import dev.localllm.harness.application.model.SessionId;

/**
 * Knowledge base switch of a session that survives a restart.
 */
public interface KnowledgeSettingsPort {

  /**
   * Reads the last stored knowledge base switch of a session.
   *
   * @param sessionId session
   * @return the switch; empty if it was never stored
   */
  Optional<Boolean> knowledgeEnabled(SessionId sessionId);

  /**
   * Stores the knowledge base switch of a session.
   *
   * @param sessionId session
   * @param enabled whether the session searches the knowledge base
   */
  void saveKnowledgeEnabled(SessionId sessionId, boolean enabled);
}
