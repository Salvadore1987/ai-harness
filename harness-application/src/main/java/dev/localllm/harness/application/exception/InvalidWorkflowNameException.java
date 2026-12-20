package dev.localllm.harness.application.exception;

/**
 * Thrown when a workflow name cannot be a file name.
 */
public class InvalidWorkflowNameException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200015";

  /**
   * Creates the exception.
   *
   * @param name the name
   */
  public InvalidWorkflowNameException(String name) {
    super(CODE, "Invalid workflow name '" + name
        + "': expected lower-case letters, digits and hyphens, at most 64 characters");
  }
}
