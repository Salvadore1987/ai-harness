package dev.localllm.harness.application.model;

import java.util.List;

/**
 * What a provider answered when its configuration was tried.
 *
 * @param models names of the models the provider offers
 * @param reply text of the answer to a short request to the default model
 */
public record ProviderTestOutcome(List<String> models, String reply) {

  /**
   * Makes the model list immutable.
   *
   * @param models model names
   * @param reply answer text
   */
  public ProviderTestOutcome {
    models = List.copyOf(models);
  }
}
