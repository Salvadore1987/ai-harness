package dev.localllm.harness.application.exception;

/**
 * No loaded model has the requested name or process identifier.
 */
public class ModelNotRunningException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300005";

  private final String target;

  /**
   * Creates the exception.
   *
   * @param target requested model name or process identifier
   */
  public ModelNotRunningException(String target) {
    super(CODE, "No loaded model matches " + target);
    this.target = target;
  }

  /**
   * Requested model name or process identifier.
   *
   * @return name or process identifier
   */
  public String getTarget() {
    return target;
  }
}
