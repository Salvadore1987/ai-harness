package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;

/**
 * Answers a decision; {@link ExecuteWorkflowRunUseCase} has to follow.
 */
public interface DecideWorkflowNodeUseCase {

  /**
   * Answers a decision; {@link ExecuteWorkflowRunUseCase} has to follow.
   *
   * @param command which run
   * @throws dev.localllm.harness.application.exception.WorkflowRunStateException
   *     if the node does not wait or has no such outcome
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException
   *     if a run is executed already
   */
  void execute(DecideWorkflowNodeCommand command);
}
