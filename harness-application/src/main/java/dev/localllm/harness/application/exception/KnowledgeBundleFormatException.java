package dev.localllm.harness.application.exception;

/**
 * Thrown when a knowledge bundle has an unknown format or version or is damaged.
 */
public class KnowledgeBundleFormatException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200013";

  /**
   * Creates the exception.
   *
   * @param reason what is wrong with the bundle
   */
  public KnowledgeBundleFormatException(String reason) {
    super(CODE, "Invalid knowledge bundle: " + reason);
  }
}
