package dev.localllm.harness.application.exception;

/**
 * A turn is already running: another turn, or a change of the session, has to wait for it to
 * finish or to be cancelled.
 */
public class TurnInProgressException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Code of the exception. */
  public static final String CODE = "200002";

  /**
   * Creates the exception.
   *
   * @param operation what was refused, such as {@code turn.send}
   */
  public TurnInProgressException(String operation) {
    super(CODE, "A turn is in progress, " + operation + " has to wait");
  }
}
