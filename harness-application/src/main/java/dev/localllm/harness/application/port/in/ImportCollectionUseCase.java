package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ImportCollectionCommand;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;

/**
 * Creates a collection from an exported bundle.
 */
public interface ImportCollectionUseCase {

  /**
   * Creates a collection from an exported bundle; blocks while the text is embedded, if the
   * vectors are absent or of another model.
   *
   * @param command the bundle
   * @return the new collection
   * @throws dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException if the
   *     file does not exist
   * @throws dev.localllm.harness.application.exception.KnowledgeBundleFormatException for a
   *     damaged file or one of another format
   * @throws dev.localllm.harness.application.exception.KnowledgeRequiresProjectException for a
   *     project collection in a chat
   */
  ImportedCollectionResult execute(ImportCollectionCommand command);
}
