package dev.localllm.harness.infrastructure.in.rpc;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.WorkflowRunBusyException;

/**
 * A workflow run executes, so the client cannot start a turn or another run. A run that waits
 * for a decision does not count.
 */
public class WorkflowRunInProgressException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param method the refused method
   */
  public WorkflowRunInProgressException(String method) {
    super(WorkflowRunBusyException.CODE, "A workflow run executes, " + method + " must wait");
  }
}
