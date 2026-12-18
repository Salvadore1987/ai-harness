package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;

/**
 * Stored providers kept in memory in the order they were added.
 */
public final class InMemoryProviderDefinitionPort implements ProviderDefinitionPort {

  private final List<ProviderDefinition> definitions = new ArrayList<>();

  @Override
  public List<ProviderDefinition> findAll() {
    return List.copyOf(definitions);
  }

  @Override
  public void save(ProviderDefinition definition) {
    definitions.removeIf(stored -> stored.provider().equals(definition.provider()));
    definitions.add(definition);
  }

  @Override
  public void delete(ProviderId provider) {
    definitions.removeIf(stored -> stored.provider().equals(provider));
  }
}
