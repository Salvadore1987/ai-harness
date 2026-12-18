package dev.localllm.harness.application.exception;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * The requested LLM provider cannot be used in this run, for example because its API key is not
 * set or was rejected.
 */
public class ProviderUnavailableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500003";

  private final ProviderId provider;
  private final @Nullable ProviderKind kind;
  private final Reason reason;

  /**
   * Creates the exception for a provider that is not configured in this run.
   *
   * @param provider the unavailable provider
   * @param kind protocol of the provider, {@code null} if no such provider is configured
   */
  public ProviderUnavailableException(ProviderId provider, @Nullable ProviderKind kind) {
    this(provider, kind, Reason.NOT_CONFIGURED, null);
  }

  /**
   * Creates the exception.
   *
   * @param provider the unavailable provider
   * @param kind protocol of the provider, {@code null} if no such provider is configured
   * @param reason why the provider cannot be used
   * @param cause underlying failure, if any
   */
  public ProviderUnavailableException(
      ProviderId provider, @Nullable ProviderKind kind, Reason reason,
      @Nullable Throwable cause) {
    super(CODE, "Provider " + provider + " is not available: " + reason, cause);
    this.provider = provider;
    this.kind = kind;
    this.reason = reason;
  }

  /**
   * The unavailable provider.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }

  /**
   * Protocol of the provider, if it is configured.
   *
   * @return kind, {@code null} if no such provider is configured
   */
  public @Nullable ProviderKind getKind() {
    return kind;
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
