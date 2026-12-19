package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.Secret;

/**
 * What a provider module offers for its {@link ProviderKind}: the presets of the kind, the
 * provider built from the environment, and new {@link LlmProviderAdapters} for any configuration
 * of the kind.
 *
 * <p>The factory is created once; the providers are created and replaced at runtime, whenever the
 * user adds or changes one, so the module keeps no provider in its beans.
 */
public interface LlmProviderFactory {

  /**
   * Protocol the providers of this factory speak.
   *
   * @return kind
   */
  ProviderKind kind();

  /**
   * Presets of this kind the user can add a provider from.
   *
   * @return presets in the order they are offered
   */
  List<ProviderPreset> presets();

  /**
   * Provider of this kind built from the environment variables and the module settings, such as
   * {@code anthropic} from {@code ANTHROPIC_API_KEY}.
   *
   * @return the provider with source {@code ENVIRONMENT}; empty if the environment configures none
   */
  Optional<ProviderDefinition> environmentProvider();

  /**
   * API key of the provider built from the environment.
   *
   * @return the key; empty if the environment sets none
   */
  Optional<Secret> environmentSecret();

  /**
   * Creates the adapters of one provider; nothing is sent to the provider yet.
   *
   * @param definition configuration of the provider, of the kind of this factory
   * @param apiKey key sent with the requests; empty to send them without one
   * @return new adapters, closed by the caller when the provider is replaced
   * @throws IllegalArgumentException if the configuration is not of this kind
   */
  LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey);
}
