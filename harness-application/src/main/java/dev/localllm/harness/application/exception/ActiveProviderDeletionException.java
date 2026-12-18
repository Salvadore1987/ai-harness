package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;

/**
 * The provider in use cannot be removed: the current session would lose its model.
 */
public class ActiveProviderDeletionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300011";

  private final ProviderId provider;

  /**
   * Creates the exception.
   *
   * @param provider the provider in use
   */
  public ActiveProviderDeletionException(ProviderId provider) {
    super(CODE, "Provider " + provider + " is in use and cannot be removed");
    this.provider = provider;
  }

  /**
   * The provider in use.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }
}
