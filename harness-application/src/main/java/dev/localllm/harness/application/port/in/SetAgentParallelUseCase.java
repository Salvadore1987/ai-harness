package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.SetAgentParallelCommand;

/**
 * Changes how many agents of one turn may work at a time, for the whole process.
 */
public interface SetAgentParallelUseCase {

  /**
   * Changes the limit of the next turns.
   *
   * @param command the new limit
   * @return the limit in effect
   * @throws IllegalArgumentException if it is out of range
   */
  int execute(SetAgentParallelCommand command);
}
