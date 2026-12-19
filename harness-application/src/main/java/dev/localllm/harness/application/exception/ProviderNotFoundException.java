package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;

/**
 * No provider with the requested id is configured.
 */
public class ProviderNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300010";

  private final ProviderId provider;

  /**
   * Creates the exception.
   *
   * @param provider the requested id
   */
  public ProviderNotFoundException(ProviderId provider) {
    super(CODE, "No provider " + provider + " is configured");
    this.provider = provider;
  }

  /**
   * The requested id.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }
}
