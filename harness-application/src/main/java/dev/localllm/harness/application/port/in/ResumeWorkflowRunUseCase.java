package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;

/**
 * Prepares a stopped run to go on; {@link ExecuteWorkflowRunUseCase} has to follow.
 */
public interface ResumeWorkflowRunUseCase {

  /**
   * Prepares a stopped run to go on; {@link ExecuteWorkflowRunUseCase} has to follow.
   *
   * @param command which run
   * @throws dev.localllm.harness.application.exception.WorkflowRunStateException
   *     if the run is completed or waits for a decision
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException
   *     if a run is executed already
   */
  void execute(ResumeWorkflowRunCommand command);
}
