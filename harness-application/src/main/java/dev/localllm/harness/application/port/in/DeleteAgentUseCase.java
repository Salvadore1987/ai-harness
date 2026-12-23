package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteAgentCommand;

/**
 * Deletes an agent file.
 */
public interface DeleteAgentUseCase {

  /**
   * Deletes an agent file.
   *
   * @param command which agent
   * @return whether there was one
   */
  boolean execute(DeleteAgentCommand command);
}
