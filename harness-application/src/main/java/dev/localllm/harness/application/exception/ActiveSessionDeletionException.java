package dev.localllm.harness.application.exception;

/**
 * The session in use cannot be deleted: the conversation would lose its storage mid-way.
 */
public class ActiveSessionDeletionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300006";

  /**
   * Creates the exception.
   *
   * @param sessionId identifier of the session in use
   */
  public ActiveSessionDeletionException(String sessionId) {
    super(CODE, "Session " + sessionId + " is in use and cannot be deleted");
  }
}
