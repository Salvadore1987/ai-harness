package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.CancelIndexingCommand;

/**
 * Stops the indexing of a collection after the current document.
 */
public interface CancelIndexingUseCase {

  /**
   * Stops the indexing of a collection after the current document.
   *
   * @param command which collection
   * @return {@code true} if an indexing was running
   */
  boolean execute(CancelIndexingCommand command);
}
