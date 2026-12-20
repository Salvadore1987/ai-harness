package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.UpdateCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;

/**
 * Adds or removes sources of a collection, or switches it on or off.
 */
public interface UpdateCollectionUseCase {

  /**
   * Adds or removes sources of a collection, or switches it on or off.
   *
   * @param command what to change
   * @return the changed collection; the documents of removed sources leave the index at once,
   *     added sources are indexed by the next indexing
   * @throws dev.localllm.harness.application.exception.IndexingInProgressException when sources
   *     change during indexing
   */
  KnowledgeCollectionResult execute(UpdateCollectionCommand command);
}
