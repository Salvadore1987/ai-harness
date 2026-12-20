package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ExportCollectionCommand;
import dev.localllm.harness.application.dto.result.ExportedCollectionResult;

/**
 * Exports a collection for another system; the file contains the text of the documents.
 */
public interface ExportCollectionUseCase {

  /**
   * Exports a collection for another system; the file contains the text of the documents.
   *
   * @param command what to export and where
   * @return the written file
   * @throws dev.localllm.harness.application.exception.CollectionNotFoundException for an unknown
   *     collection
   * @throws dev.localllm.harness.application.exception.IndexingInProgressException during
   *     indexing
   */
  ExportedCollectionResult execute(ExportCollectionCommand command);
}
