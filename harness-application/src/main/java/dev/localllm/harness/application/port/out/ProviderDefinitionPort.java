package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderSettings;

/**
 * Storage of the providers the user added, as the values they set; the values of the presets and
 * the API keys, kept by {@link SecretStorePort}, are not stored here.
 */
public interface ProviderDefinitionPort {

  /**
   * Reads every stored provider.
   *
   * @return stored providers, in any order
   */
  List<ProviderSettings> findAll();

  /**
   * Looks up one stored provider.
   *
   * @param provider id of the provider
   * @return the provider, empty if none is stored with this id
   */
  default Optional<ProviderSettings> find(ProviderId provider) {
    return findAll().stream().filter(settings -> settings.provider().equals(provider))
        .findFirst();
  }

  /**
   * Stores a new provider or replaces the one with the same id.
   *
   * @param settings provider to store
   */
  void save(ProviderSettings settings);

  /**
   * Removes a stored provider; an unknown id is ignored.
   *
   * @param provider id of the provider
   */
  void delete(ProviderId provider);
}
