package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.SetAgentParallelCommand;
import dev.localllm.harness.application.port.in.SetAgentParallelUseCase;

/**
 * Changes the limit of the agents that work at a time.
 */
public class SetAgentParallelService implements SetAgentParallelUseCase {

  private final AgentParallelLimit limit;

  /**
   * Creates the service.
   *
   * @param limit limit of the process
   */
  public SetAgentParallelService(AgentParallelLimit limit) {
    this.limit = limit;
  }

  @Override
  public int execute(SetAgentParallelCommand command) {
    limit.set(command.maxParallel());
    return limit.get();
  }
}
