package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * The server of an LLM provider rejected a request or returned an unexpected error.
 */
public class LlmResponseException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500002";

  private final ProviderId provider;
  private final ProviderKind kind;

  /**
   * Creates the exception for an answer the server sent successfully but that cannot be used,
   * for example a refusal.
   *
   * @param provider provider that answered
   * @param kind protocol of the provider
   * @param message description of the answer
   */
  public LlmResponseException(ProviderId provider, ProviderKind kind, String message) {
    super(CODE, message);
    this.provider = provider;
    this.kind = kind;
  }

  /**
   * Creates the exception.
   *
   * @param provider provider that failed
   * @param kind protocol of the provider
   * @param message description returned by the server
   * @param cause underlying failure
   */
  public LlmResponseException(ProviderId provider, ProviderKind kind, String message,
      Throwable cause) {
    super(CODE, message, cause);
    this.provider = provider;
    this.kind = kind;
  }

  /**
   * Provider that failed.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }

  /**
   * Protocol of the provider.
   *
   * @return kind
   */
  public ProviderKind getKind() {
    return kind;
  }
}
