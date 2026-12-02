package dev.localllm.harness.application.exception;

import dev.localllm.harness.application.model.LlmProvider;

/**
 * The requested model is not offered by the provider: not installed on Ollama, unknown to the
 * Claude API.
 */
public class ModelNotFoundException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "300001";

  private final LlmProvider provider;
  private final String model;

  /**
   * Creates the exception.
   *
   * @param provider provider that was asked for the model
   * @param model name of the missing model
   */
  public ModelNotFoundException(LlmProvider provider, String model) {
    super(CODE, "Model " + model + " is not offered by provider " + provider);
    this.provider = provider;
    this.model = model;
  }

  /**
   * Provider that was asked for the model.
   *
   * @return provider
   */
  public LlmProvider getProvider() {
    return provider;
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
