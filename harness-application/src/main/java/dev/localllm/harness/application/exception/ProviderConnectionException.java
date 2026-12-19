package dev.localllm.harness.application.exception;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;

/**
 * Trying the configuration of a provider failed: the provider did not answer, refused the key or
 * the model, or answered with an error.
 */
public class ProviderConnectionException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500004";

  private final ProviderId provider;
  private final Reason reason;
  private final String detail;

  /**
   * Creates the exception.
   *
   * @param provider the provider tried
   * @param reason why the attempt failed
   * @param detail what the provider or the network reported, without the key
   * @param cause underlying failure, if any
   */
  public ProviderConnectionException(ProviderId provider, Reason reason, String detail,
      @Nullable Throwable cause) {
    super(CODE, "Connection to provider " + provider + " failed (" + reason + "): " + detail,
        cause);
    this.provider = provider;
    this.reason = reason;
    this.detail = detail;
  }

  /**
   * The provider tried.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }

  /**
   * Why the attempt failed.
   *
   * @return reason
   */
  public Reason getReason() {
    return reason;
  }

  /**
   * What the provider or the network reported.
   *
   * @return detail
   */
  public String getDetail() {
    return detail;
  }

  /**
   * Why trying a provider failed.
   */
  public enum Reason {
    /** The address does not answer: wrong URL, no network, server down. */
    UNREACHABLE,
    /** The provider refused the API key. */
    CREDENTIALS_REJECTED,
    /** The provider does not offer the default model. */
    MODEL_NOT_FOUND,
    /** The provider answered with another error, such as a rate limit. */
    FAILED
  }
}
