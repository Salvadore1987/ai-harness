package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;

/**
 * Storage of the providers the user added; their API keys are kept by {@link SecretStorePort}.
 */
public interface ProviderDefinitionPort {

  /**
   * Reads every stored provider.
   *
   * @return stored providers, in any order
   */
  List<ProviderDefinition> findAll();

  /**
   * Looks up one stored provider.
   *
   * @param provider id of the provider
   * @return the provider, empty if none is stored with this id
   */
  default Optional<ProviderDefinition> find(ProviderId provider) {
    return findAll().stream().filter(definition -> definition.provider().equals(provider))
        .findFirst();
  }

  /**
   * Stores a new provider or replaces the one with the same id.
   *
   * @param definition provider to store
   */
  void save(ProviderDefinition definition);

  /**
   * Removes a stored provider; an unknown id is ignored.
   *
   * @param provider id of the provider
   */
  void delete(ProviderId provider);
}
