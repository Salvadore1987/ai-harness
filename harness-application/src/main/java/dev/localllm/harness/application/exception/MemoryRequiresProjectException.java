package dev.localllm.harness.application.exception;

/**
 * Thrown when a project memory entry is saved outside a project.
 */
public class MemoryRequiresProjectException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200004";

  /**
   * Creates the exception.
   *
   * @param workingDirectory directory of the session
   */
  public MemoryRequiresProjectException(String workingDirectory) {
    super(CODE, workingDirectory + " is not a project, save the entry to the global memory");
  }
}
