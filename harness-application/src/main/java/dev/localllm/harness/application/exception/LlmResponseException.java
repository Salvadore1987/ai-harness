package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.LlmProvider;

/**
 * The server of an LLM provider rejected a request or returned an unexpected error.
 */
public class LlmResponseException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500002";

  private final LlmProvider provider;

  /**
   * Creates the exception for an answer the server sent successfully but that cannot be used,
   * for example a refusal.
   *
   * @param provider provider that answered
   * @param message description of the answer
   */
  public LlmResponseException(LlmProvider provider, String message) {
    super(CODE, message);
    this.provider = provider;
  }

  /**
   * Creates the exception.
   *
   * @param provider provider that failed
   * @param message description returned by the server
   * @param cause underlying failure
   */
  public LlmResponseException(LlmProvider provider, String message, Throwable cause) {
    super(CODE, message, cause);
    this.provider = provider;
  }

  /**
   * Provider that failed.
   *
   * @return provider
   */
  public LlmProvider getProvider() {
    return provider;
  }
}
