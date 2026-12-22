package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.CancelWorkflowRunCommand;

/**
 * Cancels a run of this process, or one that waits for a decision.
 */
public interface CancelWorkflowRunUseCase {

  /**
   * Cancels a run of this process, or one that waits for a decision.
   *
   * @param command which run
   * @return whether there was something to cancel
   */
  boolean execute(CancelWorkflowRunCommand command);
}
