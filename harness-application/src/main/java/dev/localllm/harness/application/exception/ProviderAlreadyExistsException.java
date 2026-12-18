package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;

/**
 * A provider with the requested id is already stored.
 */
public class ProviderAlreadyExistsException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200008";

  private final ProviderId provider;

  /**
   * Creates the exception.
   *
   * @param provider the id in use
   */
  public ProviderAlreadyExistsException(ProviderId provider) {
    super(CODE, "Provider " + provider + " already exists");
    this.provider = provider;
  }

  /**
   * The id in use.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }
}
