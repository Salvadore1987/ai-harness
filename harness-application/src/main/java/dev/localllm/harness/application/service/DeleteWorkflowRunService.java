package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteWorkflowRunCommand;
import dev.localllm.harness.application.port.in.DeleteWorkflowRunUseCase;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Deletes a run with its feed.
 */
public class DeleteWorkflowRunService implements DeleteWorkflowRunUseCase {

  private final WorkflowRunPort runPort;

  /**
   * Creates the service.
   *
   * @param runPort stored runs
   */
  public DeleteWorkflowRunService(
      WorkflowRunPort runPort) {
    this.runPort = runPort;
  }

  @Override
  public boolean execute(DeleteWorkflowRunCommand command) {
    return runPort.delete(command.runId());
  }
}
