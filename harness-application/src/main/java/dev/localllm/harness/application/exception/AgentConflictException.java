package dev.localllm.harness.application.exception;

/**
 * Thrown when an agent file changed since it was read, or a new one would replace it.
 */
public class AgentConflictException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200023";

  /**
   * Creates the exception.
   *
   * @param name agent name
   */
  public AgentConflictException(String name) {
    super(CODE, "Agent " + name + " was changed by someone else");
  }
}
