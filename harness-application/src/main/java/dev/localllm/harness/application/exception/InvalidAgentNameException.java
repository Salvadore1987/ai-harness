package dev.localllm.harness.application.exception;

/**
 * Thrown when an agent name cannot be a file name.
 */
public class InvalidAgentNameException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200022";

  /**
   * Creates the exception.
   *
   * @param name the name
   */
  public InvalidAgentNameException(String name) {
    super(CODE, "Invalid agent name '" + name
        + "': expected lower-case letters, digits and hyphens, at most 64 characters");
  }
}
