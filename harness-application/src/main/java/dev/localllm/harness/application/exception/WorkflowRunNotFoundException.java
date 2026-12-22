package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Thrown when there is no run with the requested id.
 */
public class WorkflowRunNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300016";

  /**
   * Creates the exception.
   *
   * @param runId requested id
   */
  public WorkflowRunNotFoundException(WorkflowRunId runId) {
    super(CODE, "No workflow run " + runId);
  }
}
