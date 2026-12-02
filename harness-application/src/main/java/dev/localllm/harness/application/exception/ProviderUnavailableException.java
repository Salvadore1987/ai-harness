package dev.localllm.harness.application.exception;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.LlmProvider;

/**
 * The requested LLM provider cannot be used in this run, for example because its API key is not
 * set or was rejected.
 */
public class ProviderUnavailableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500003";

  private final LlmProvider provider;
  private final Reason reason;

  /**
   * Creates the exception for a provider that is not configured in this run.
   *
   * @param provider the unavailable provider
   */
  public ProviderUnavailableException(LlmProvider provider) {
    this(provider, Reason.NOT_CONFIGURED, null);
  }

  /**
   * Creates the exception.
   *
   * @param provider the unavailable provider
   * @param reason why the provider cannot be used
   * @param cause underlying failure, if any
   */
  public ProviderUnavailableException(
      LlmProvider provider, Reason reason, @Nullable Throwable cause) {
    super(CODE, "Provider " + provider + " is not available: " + reason, cause);
    this.provider = provider;
    this.reason = reason;
  }

  /**
   * The unavailable provider.
   *
   * @return provider
   */
  public LlmProvider getProvider() {
    return provider;
  }

  /**
   * Why the provider cannot be used.
   *
   * @return reason
   */
  public Reason getReason() {
    return reason;
  }

  /**
   * Why a provider cannot be used.
   */
  public enum Reason {
    /** The provider module is missing or its credentials are not set. */
    NOT_CONFIGURED,
    /** The provider rejected the configured credentials. */
    CREDENTIALS_REJECTED
  }
}
