package dev.localllm.harness.application.exception;

/**
 * Thrown when a new agent has the name of an existing one of the same scope.
 */
public class AgentAlreadyExistsException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200025";

  /**
   * Creates the exception.
   *
   * @param name agent name
   */
  public AgentAlreadyExistsException(String name) {
    super(CODE, "Agent " + name + " already exists and cannot be changed, choose another name");
  }
}
