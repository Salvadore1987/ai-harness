package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * The state of the run does not allow the operation.
 */
public class WorkflowRunStateException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200020";

  /**
   * Creates the exception.
   *
   * @param runId the run
   * @param message what is not possible
   */
  public WorkflowRunStateException(WorkflowRunId runId, String message) {
    super(CODE, "Workflow run " + runId + ": " + message);
  }
}
