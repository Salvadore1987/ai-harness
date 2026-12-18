package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;

/**
 * Saves a fact; a project entry needs a project.
 */
public interface AddMemoryUseCase {

  /**
   * Saves a fact; a project entry needs a project.
   *
   * @param command what to do
   * @return the entry
   * @throws dev.localllm.harness.application.exception.MemoryRequiresProjectException
   *     for a project entry in a chat
   */
  MemoryEntryResult execute(AddMemoryCommand command);
}
