package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.AddSessionToKnowledgeCommand;
import dev.localllm.harness.application.dto.result.IndexingResult;

/**
 * Adds a session to the collection of saved conversations and indexes it.
 */
public interface AddSessionToKnowledgeUseCase {

  /**
   * Adds a session to the collection of saved conversations and indexes it.
   *
   * @param command which session
   * @return what was indexed
   * @throws dev.localllm.harness.application.exception.SessionNotFoundException for a session
   *     without messages
   */
  IndexingResult execute(AddSessionToKnowledgeCommand command);
}
