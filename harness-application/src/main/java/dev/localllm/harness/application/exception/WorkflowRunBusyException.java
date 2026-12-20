package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * The run, or another one of this process, is still running.
 */
public class WorkflowRunBusyException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200019";

  /**
   * Creates the exception.
   *
   * @param runId the run that is in the way
   */
  public WorkflowRunBusyException(WorkflowRunId runId) {
    super(CODE, "Workflow run " + runId + " is still running");
  }
}
