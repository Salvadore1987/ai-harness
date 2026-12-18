package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * The server of an LLM provider cannot be reached.
 */
public class LlmUnavailableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500001";

  private final ProviderId provider;
  private final ProviderKind kind;
  private final String baseUrl;

  /**
   * Creates the exception.
   *
   * @param provider provider whose server did not respond
   * @param kind protocol of the provider
   * @param baseUrl address of the server that did not respond
   * @param cause underlying connection failure
   */
  public LlmUnavailableException(ProviderId provider, ProviderKind kind, String baseUrl,
      Throwable cause) {
    super(CODE, "Provider " + provider + " is not reachable at " + baseUrl, cause);
    this.provider = provider;
    this.kind = kind;
    this.baseUrl = baseUrl;
  }

  /**
   * Provider whose server did not respond.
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

  /**
   * Address of the server that did not respond.
   *
   * @return base URL of the server
   */
  public String getBaseUrl() {
    return baseUrl;
  }
}
