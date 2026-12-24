package dev.localllm.harness.application.exception;

/**
 * Thrown when there is no agent file with the requested name.
 */
public class AgentNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300017";

  /**
   * Creates the exception.
   *
   * @param name requested name
   */
  public AgentNotFoundException(String name) {
    super(CODE, "No agent named " + name);
  }
}
