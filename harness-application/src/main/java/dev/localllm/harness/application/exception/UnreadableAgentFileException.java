package dev.localllm.harness.application.exception;

/**
 * Thrown when a file is not an agent file.
 */
public class UnreadableAgentFileException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200027";

  /**
   * Creates the exception.
   *
   * @param detail why, for the user
   */
  public UnreadableAgentFileException(String detail) {
    super(CODE, detail);
  }
}
