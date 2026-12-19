package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;

/**
 * Creates a knowledge collection with the active embedding model.
 */
public interface CreateCollectionUseCase {

  /**
   * Creates a knowledge collection with the active embedding model.
   *
   * @param command what to create
   * @return the collection
   * @throws dev.localllm.harness.application.exception.InvalidCollectionNameException for a
   *     name that is not a slug or is taken
   * @throws dev.localllm.harness.application.exception.KnowledgeRequiresProjectException for a
   *     project collection in a chat
   * @throws dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException for a
   *     missing source
   */
  KnowledgeCollectionResult execute(CreateCollectionCommand command);
}
