package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteWorkflowRunCommand;

/**
 * Deletes a run with its feed.
 */
public interface DeleteWorkflowRunUseCase {

  /**
   * Deletes a run with its feed.
   *
   * @param command which run
   * @return whether there was one
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException
   *     if a run is executed already
   */
  boolean execute(DeleteWorkflowRunCommand command);
}
