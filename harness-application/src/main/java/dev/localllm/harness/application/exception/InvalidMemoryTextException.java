package dev.localllm.harness.application.exception;

/**
 * Thrown when the text of a memory entry is empty or too long.
 */
public class InvalidMemoryTextException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200005";

  /**
   * Creates the exception.
   *
   * @param reason what is wrong with the text
   */
  public InvalidMemoryTextException(String reason) {
    super(CODE, "Invalid memory text: " + reason);
  }
}
