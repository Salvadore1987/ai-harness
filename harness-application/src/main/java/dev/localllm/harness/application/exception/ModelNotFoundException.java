package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import org.jspecify.annotations.Nullable;

/**
 * The requested model is not offered by the provider: not installed on Ollama, unknown to the
 * Claude API.
 */
public class ModelNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300001";

  private final ProviderId provider;
  private final @Nullable ProviderKind kind;
  private final String model;

  /**
   * Creates the exception.
   *
   * @param provider provider that was asked for the model
   * @param kind protocol of the provider, {@code null} if no such provider is configured
   * @param model name of the missing model
   */
  public ModelNotFoundException(ProviderId provider, @Nullable ProviderKind kind, String model) {
    super(CODE, "Model " + model + " is not offered by provider " + provider);
    this.provider = provider;
    this.kind = kind;
    this.model = model;
  }

  /**
   * Provider that was asked for the model.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }

  /**
   * Protocol of the provider.
   *
   * @return kind, {@code null} if no such provider is configured
   */
  public @Nullable ProviderKind getKind() {
    return kind;
  }

  /**
   * Name of the missing model.
   *
   * @return model name
   */
  public String getModel() {
    return model;
  }
}
