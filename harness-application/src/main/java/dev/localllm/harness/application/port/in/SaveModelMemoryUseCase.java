package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.exception.InvalidMemoryTextException;
import dev.localllm.harness.application.exception.MemoryRequiresProjectException;

/**
 * The model saves a fact during a turn; the user sees the change.
 */
public interface SaveModelMemoryUseCase {

  /** Name of the tool that runs this use case. */
  String TOOL_NAME = "memory_save";

  /**
   * Saves the entry and reports it to the presentation of the turn.
   *
   * @param command scope, directory and text of the entry
   * @return the saved entry
   * @throws InvalidMemoryTextException if the text is blank or too long
   * @throws MemoryRequiresProjectException if a project entry is saved outside a project
   */
  MemoryEntryResult execute(AddMemoryCommand command);
}
