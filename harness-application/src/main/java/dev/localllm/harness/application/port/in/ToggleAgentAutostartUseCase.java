package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.result.AgentAutostartResult;

/**
 * Switches the autostart of the agents of a session on or off.
 */
public interface ToggleAgentAutostartUseCase {

  /**
   * Changes the switch and stores it for a resumed session.
   *
   * @param command session and the new value
   * @return the switch
   */
  AgentAutostartResult execute(ToggleAgentAutostartCommand command);
}
