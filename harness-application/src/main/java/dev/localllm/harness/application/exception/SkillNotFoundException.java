package dev.localllm.harness.application.exception;

/**
 * No skill with the requested name is visible to the session.
 */
public class SkillNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300008";

  /**
   * Creates the exception.
   *
   * @param name requested name
   */
  public SkillNotFoundException(String name) {
    super(CODE, "No skill named " + name);
  }
}
