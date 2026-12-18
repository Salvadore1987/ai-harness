package dev.localllm.harness.application.exception;

/**
 * Thrown when {@code /init} is asked for outside a project.
 */
public class InitRequiresProjectException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200003";

  /**
   * Creates the exception.
   *
   * @param workingDirectory directory of the session
   */
  public InitRequiresProjectException(String workingDirectory) {
    super(CODE, workingDirectory + " is not a project, INIT.md is created only in projects");
  }
}
