package dev.localllm.harness.application.exception;

/**
 * Thrown when a new agent has mistakes or cannot be read.
 */
public class InvalidAgentDefinitionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200026";

  /**
   * Creates the exception.
   *
   * @param detail what is wrong
   */
  public InvalidAgentDefinitionException(String detail) {
    super(CODE, "The agent is not created: " + detail);
  }
}
