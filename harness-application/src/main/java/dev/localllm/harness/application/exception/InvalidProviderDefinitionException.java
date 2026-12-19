package dev.localllm.harness.application.exception;

/**
 * The configuration of a provider entered by the user cannot be used.
 */
public class InvalidProviderDefinitionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200007";

  private final Problem problem;
  private final String detail;

  /**
   * Creates the exception.
   *
   * @param problem which part of the configuration is wrong
   * @param detail the wrong value or what is wrong with it, without any secret
   */
  public InvalidProviderDefinitionException(Problem problem, String detail) {
    super(CODE, "Invalid provider configuration (" + problem + "): " + detail);
    this.problem = problem;
    this.detail = detail;
  }

  /**
   * Which part of the configuration is wrong.
   *
   * @return problem
   */
  public Problem getProblem() {
    return problem;
  }

  /**
   * The wrong value or what is wrong with it.
   *
   * @return detail
   */
  public String getDetail() {
    return detail;
  }

  /**
   * Part of a provider configuration that can be wrong.
   */
  public enum Problem {
    /** No preset has the requested id. */
    UNKNOWN_PRESET,
    /** A stored provider cannot move to another preset: its protocol would change. */
    PRESET_CHANGED,
    /** The name is blank or too long. */
    DISPLAY_NAME,
    /** The address is missing or is not an http(s) URL. */
    BASE_URL,
    /** The default model is missing. */
    DEFAULT_MODEL,
    /** A model has no name, a repeated name or a context window that is not positive. */
    MODELS,
    /** A header has an invalid name or a line break in its value. */
    HEADERS,
    /** The fallback context window is not positive. */
    CONTEXT_LENGTH,
    /** The preset has no option of this name, or the option does not take the value. */
    OPTIONS,
    /** The provider needs an API key and none is given or stored. */
    KEY_REQUIRED
  }
}
