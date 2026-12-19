package dev.localllm.harness.application.fixture;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.SecretStorePort;

/**
 * Keys kept in memory, unencrypted.
 */
public final class InMemorySecretStorePort implements SecretStorePort {

  private final Map<ProviderId, Secret> secrets = new HashMap<>();

  @Override
  public Optional<Secret> find(ProviderId provider) {
    return Optional.ofNullable(secrets.get(provider));
  }

  @Override
  public void put(ProviderId provider, Secret secret) {
    secrets.put(provider, secret);
  }

  @Override
  public void delete(ProviderId provider) {
    secrets.remove(provider);
  }
}
