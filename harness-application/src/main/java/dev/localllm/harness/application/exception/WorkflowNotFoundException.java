package dev.localllm.harness.application.exception;

/**
 * Thrown when there is no workflow file with the requested name.
 */
public class WorkflowNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300015";

  /**
   * Creates the exception.
   *
   * @param name requested name
   */
  public WorkflowNotFoundException(String name) {
    super(CODE, "No workflow named " + name);
  }
}
