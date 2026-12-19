package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;

/**
 * Deletes a collection with its index.
 */
public interface DeleteCollectionUseCase {

  /**
   * Deletes a collection with its index.
   *
   * @param command what to delete
   * @return the deleted collection
   * @throws dev.localllm.harness.application.exception.IndexingInProgressException during
   *     indexing
   */
  KnowledgeCollectionResult execute(DeleteCollectionCommand command);
}
