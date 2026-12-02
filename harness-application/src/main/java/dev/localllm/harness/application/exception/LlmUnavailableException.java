package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.LlmProvider;

/**
 * The server of an LLM provider cannot be reached.
 */
public class LlmUnavailableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500001";

  private final LlmProvider provider;
  private final String baseUrl;

  /**
   * Creates the exception.
   *
   * @param provider provider whose server did not respond
   * @param baseUrl address of the server that did not respond
   * @param cause underlying connection failure
   */
  public LlmUnavailableException(LlmProvider provider, String baseUrl, Throwable cause) {
    super(CODE, "Provider " + provider + " is not reachable at " + baseUrl, cause);
    this.provider = provider;
    this.baseUrl = baseUrl;
  }

  /**
   * Provider whose server did not respond.
   *
   * @return provider
   */
  public LlmProvider getProvider() {
    return provider;
  }

  /**
   * Address of the server that did not respond.
   *
   * @return base URL of the server
   */
  public String getBaseUrl() {
    return baseUrl;
  }
}
