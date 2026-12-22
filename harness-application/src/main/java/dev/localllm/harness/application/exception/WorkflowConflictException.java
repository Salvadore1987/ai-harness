package dev.localllm.harness.application.exception;

/**
 * Thrown when a workflow file changed since it was read, or a new one would replace it.
 */
public class WorkflowConflictException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200017";

  /**
   * Creates the exception.
   *
   * @param name workflow name
   */
  public WorkflowConflictException(String name) {
    super(CODE, "Workflow " + name + " was changed by someone else");
  }
}
