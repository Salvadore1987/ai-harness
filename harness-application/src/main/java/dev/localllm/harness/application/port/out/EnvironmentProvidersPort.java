package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;

/**
 * Read-only providers built from environment variables and module properties, such as
 * {@code anthropic} from {@code ANTHROPIC_API_KEY}.
 */
public interface EnvironmentProvidersPort {

  /**
   * Returns the providers of the environment.
   *
   * @return providers with source {@code ENVIRONMENT}, in any order
   */
  List<ProviderDefinition> findAll();

  /**
   * Returns the key a provider of the environment is configured with.
   *
   * @param provider id of the provider
   * @return the key, empty if the provider has none or is not in the environment
   */
  Optional<Secret> findSecret(ProviderId provider);
}
