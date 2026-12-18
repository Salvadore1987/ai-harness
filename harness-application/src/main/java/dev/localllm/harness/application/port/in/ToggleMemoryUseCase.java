package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;

/**
 * Switches the long-term memory of a session on or off; the entries stay.
 */
public interface ToggleMemoryUseCase {

  /**
   * Changes the switch and stores it for a resumed session.
   *
   * @param command session and the new value
   * @return the switch
   */
  MemoryToggleResult execute(ToggleMemoryCommand command);
}
