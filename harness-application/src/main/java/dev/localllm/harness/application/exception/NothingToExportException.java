package dev.localllm.harness.application.exception;

/**
 * Thrown when a session has no stored messages to export.
 */
public class NothingToExportException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300009";

  /**
   * Creates the exception.
   *
   * @param sessionId session that was requested
   */
  public NothingToExportException(String sessionId) {
    super(CODE, "Session " + sessionId + " has no stored messages to export");
  }
}
