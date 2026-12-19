package dev.localllm.harness.application.exception;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * The agent engine of a provider cannot start a turn, for example because the program is not
 * installed, the user is not logged in or the harness tools could not be connected.
 */
public class AgentEngineUnavailableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "500005";

  private final ProviderId provider;
  private final ProviderKind kind;
  private final String detail;

  /**
   * Creates the exception.
   *
   * @param provider provider whose engine failed
   * @param kind protocol of the provider
   * @param detail description for the user, such as the error the engine reported
   * @param cause underlying failure, if any
   */
  public AgentEngineUnavailableException(ProviderId provider, ProviderKind kind, String detail,
      @Nullable Throwable cause) {
    super(CODE, "Agent engine of provider " + provider + " cannot start a turn: " + detail, cause);
    this.provider = provider;
    this.kind = kind;
    this.detail = detail;
  }

  /**
   * Provider whose engine failed.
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
   * Description for the user.
   *
   * @return detail
   */
  public String getDetail() {
    return detail;
  }
}
