package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;

/**
 * The provider is configured from the environment and cannot be changed or removed in the
 * harness; adding a stored provider with the same id takes its place.
 */
public class ReadOnlyProviderException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200009";

  private final ProviderId provider;

  /**
   * Creates the exception.
   *
   * @param provider the provider built from the environment
   */
  public ReadOnlyProviderException(ProviderId provider) {
    super(CODE, "Provider " + provider + " is configured from the environment and is read-only");
    this.provider = provider;
  }

  /**
   * The provider built from the environment.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }
}
