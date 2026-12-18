package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.UpdateMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;

/**
 * Changes the text of an entry.
 */
public interface UpdateMemoryUseCase {

  /**
   * Changes the text of an entry.
   *
   * @param command what to do
   * @return the entry
   * @throws dev.localllm.harness.application.exception.MemoryEntryNotFoundException
   *     for an unknown reference
   */
  MemoryEntryResult execute(UpdateMemoryCommand command);
}
