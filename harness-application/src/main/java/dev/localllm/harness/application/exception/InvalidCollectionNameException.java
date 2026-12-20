package dev.localllm.harness.application.exception;

/**
 * Thrown when a knowledge collection name is not a slug or is taken in its scope.
 */
public class InvalidCollectionNameException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200010";

  /**
   * Creates the exception.
   *
   * @param reason what is wrong with the name
   */
  public InvalidCollectionNameException(String reason) {
    super(CODE, "Invalid collection name: " + reason);
  }
}
