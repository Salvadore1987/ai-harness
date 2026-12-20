package dev.localllm.harness.application.exception;

/**
 * Thrown when a project workflow is requested outside a project.
 */
public class WorkflowRequiresProjectException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200016";

  /**
   * Creates the exception.
   *
   * @param workingDirectory directory of the session
   */
  public WorkflowRequiresProjectException(String workingDirectory) {
    super(CODE, workingDirectory + " is not a project, use a global workflow");
  }
}
