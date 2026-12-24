package dev.localllm.harness.application.exception;

/**
 * Thrown when a project agent is requested outside a project.
 */
public class AgentRequiresProjectException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200024";

  /**
   * Creates the exception.
   *
   * @param workingDirectory directory of the session
   */
  public AgentRequiresProjectException(String workingDirectory) {
    super(CODE, workingDirectory + " is not a project, use a global agent");
  }
}
