package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.result.IndexingResult;

/**
 * Indexes the new and changed documents of a collection; blocks until it is done.
 */
public interface IndexCollectionUseCase {

  /**
   * Indexes the new and changed documents of a collection; blocks until it is done.
   *
   * @param command what to index
   * @return what was indexed
   * @throws dev.localllm.harness.application.exception.IndexingInProgressException if the
   *     collection is already being indexed
   */
  IndexingResult execute(IndexCollectionCommand command);
}
