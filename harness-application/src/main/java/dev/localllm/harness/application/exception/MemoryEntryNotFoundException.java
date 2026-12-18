package dev.localllm.harness.application.exception;

/**
 * Thrown when no memory entry has the requested id.
 */
public class MemoryEntryNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300007";

  /**
   * Creates the exception.
   *
   * @param reference full or short id that was requested
   */
  public MemoryEntryNotFoundException(String reference) {
    super(CODE, "No memory entry matches " + reference);
  }
}
