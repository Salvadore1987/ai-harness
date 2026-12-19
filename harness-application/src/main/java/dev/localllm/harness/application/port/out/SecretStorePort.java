package dev.localllm.harness.application.port.out;

import java.util.Optional;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;

/**
 * Encrypted storage of the API keys of the stored providers.
 */
public interface SecretStorePort {

  /**
   * Reads the key of a provider.
   *
   * @param provider id of the provider
   * @return the key, empty if none is stored
   */
  Optional<Secret> find(ProviderId provider);

  /**
   * Stores the key of a provider, replacing the previous one.
   *
   * @param provider id of the provider
   * @param secret the key
   */
  void put(ProviderId provider, Secret secret);

  /**
   * Removes the key of a provider; a provider without a key is ignored.
   *
   * @param provider id of the provider
   */
  void delete(ProviderId provider);
}
