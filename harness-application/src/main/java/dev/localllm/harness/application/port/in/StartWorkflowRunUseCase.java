package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;

/**
 * Checks a workflow and prepares a run; {@link ExecuteWorkflowRunUseCase} has to follow.
 */
public interface StartWorkflowRunUseCase {

  /**
   * Checks a workflow and prepares a run; {@link ExecuteWorkflowRunUseCase} has to follow.
   *
   * @param command what to run
   * @return id of the run and warnings
   * @throws dev.localllm.harness.application.exception.WorkflowNotRunnableException
   *     if the workflow or its providers, models and tools are not ready
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException
   *     if a run is executed already
   */
  StartedWorkflowRunResult execute(StartWorkflowRunCommand command);
}
