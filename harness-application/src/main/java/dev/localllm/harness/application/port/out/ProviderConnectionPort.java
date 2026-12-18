package dev.localllm.harness.application.port.out;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Secret;

/**
 * Tries a provider configuration that may not be saved yet, without registering it.
 */
public interface ProviderConnectionPort {

  /**
   * Lists the models of the provider and sends a short request to its default model.
   *
   * @param definition configuration to try
   * @param secret API key; {@code null} to send requests without one
   * @return the models and the answer
   * @throws dev.localllm.harness.application.exception.ProviderConnectionException if the
   *     provider does not answer, refuses the key or the model, or answers with an error
   */
  ProviderTestOutcome test(ProviderDefinition definition, @Nullable Secret secret);
}
