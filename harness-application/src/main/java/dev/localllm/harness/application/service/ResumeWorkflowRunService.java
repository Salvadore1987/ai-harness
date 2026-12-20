package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.in.ResumeWorkflowRunUseCase;

/**
 * Lets a stopped run go on from its unfinished nodes.
 */
public class ResumeWorkflowRunService implements ResumeWorkflowRunUseCase {

  private final WorkflowRunSlot slot;

  /**
   * Creates the service.
   *
   * @param slot the run of this process
   */
  public ResumeWorkflowRunService(
      WorkflowRunSlot slot) {
    this.slot = slot;
  }

  @Override
  public void execute(ResumeWorkflowRunCommand command) {
    slot.begin(command.runId(), run -> {
      if (run.status() == WorkflowRunStatus.COMPLETED
          || run.status() == WorkflowRunStatus.WAITING) {
        throw new WorkflowRunStateException(run.id(), "a run that is " + run.status()
            + " cannot be resumed");
      }
      return run.resumed();
    });
  }
}
