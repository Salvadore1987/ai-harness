package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteWorkflowCommand;

/**
 * Deletes a workflow file.
 */
public interface DeleteWorkflowUseCase {

  /**
   * Deletes a workflow file.
   *
   * @param command which workflow
   * @return whether there was one
   */
  boolean execute(DeleteWorkflowCommand command);
}
