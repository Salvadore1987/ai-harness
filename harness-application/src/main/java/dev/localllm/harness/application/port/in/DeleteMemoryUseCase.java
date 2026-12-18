package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;

/**
 * Removes an entry.
 */
public interface DeleteMemoryUseCase {

  /**
   * Removes an entry.
   *
   * @param command what to do
   * @return the entry
   * @throws dev.localllm.harness.application.exception.MemoryEntryNotFoundException
   *     for an unknown reference
   */
  MemoryEntryResult execute(DeleteMemoryCommand command);
}
