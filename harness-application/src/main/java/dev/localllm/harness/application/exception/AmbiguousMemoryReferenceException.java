package dev.localllm.harness.application.exception;

/**
 * Thrown when a short id names more than one memory entry.
 */
public class AmbiguousMemoryReferenceException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200006";

  /**
   * Creates the exception.
   *
   * @param reference short id that was requested
   */
  public AmbiguousMemoryReferenceException(String reference) {
    super(CODE, "More than one memory entry matches " + reference + ", use the full id");
  }
}
