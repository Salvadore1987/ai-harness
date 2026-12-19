package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;

/**
 * Stored providers kept in memory in the order they were added.
 */
public final class InMemoryProviderDefinitionPort implements ProviderDefinitionPort {

  private final List<ProviderSettings> stored = new ArrayList<>();

  @Override
  public List<ProviderSettings> findAll() {
    return List.copyOf(stored);
  }

  @Override
  public void save(ProviderSettings settings) {
    stored.removeIf(existing -> existing.provider().equals(settings.provider()));
    stored.add(settings);
  }

  @Override
  public void delete(ProviderId provider) {
    stored.removeIf(existing -> existing.provider().equals(provider));
  }
}
