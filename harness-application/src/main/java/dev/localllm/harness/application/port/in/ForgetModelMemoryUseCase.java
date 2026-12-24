package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ForgetModelMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.exception.AmbiguousMemoryReferenceException;
import dev.localllm.harness.application.exception.MemoryEntryNotFoundException;

/**
 * The model removes an entry during a turn; the user sees the change.
 */
public interface ForgetModelMemoryUseCase {

  /** Name of the tool that runs this use case. */
  String TOOL_NAME = "memory_forget";

  /**
   * Removes the entry and reports it to the presentation of the turn.
   *
   * @param command full or short id of the entry
   * @return the removed entry
   * @throws MemoryEntryNotFoundException if no entry has this id
   * @throws AmbiguousMemoryReferenceException if the short id fits several entries
   */
  MemoryEntryResult execute(ForgetModelMemoryCommand command);
}
