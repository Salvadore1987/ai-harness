package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;

/**
 * Switches the knowledge base of a session on or off; the collections stay.
 */
public interface ToggleKnowledgeUseCase {

  /**
   * Changes the switch and stores it for a resumed session.
   *
   * @param command session and the new value
   * @return the switch
   */
  KnowledgeToggleResult execute(ToggleKnowledgeCommand command);
}
