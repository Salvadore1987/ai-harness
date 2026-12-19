package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListProviderDefinitionsCriteria;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;

/**
 * Lists the provider configurations in effect with whether each has a key.
 */
public class ListProviderDefinitionsQueryService implements ListProviderDefinitionsQuery {

  private final ProviderConfigurations configurations;

  /**
   * Creates the service.
   *
   * @param configurations providers in effect and their keys
   */
  public ListProviderDefinitionsQueryService(ProviderConfigurations configurations) {
    this.configurations = configurations;
  }

  @Override
  public List<ProviderDefinitionResult> execute(ListProviderDefinitionsCriteria criteria) {
    return configurations.all().stream()
        .filter(definition -> criteria.kind() == null || definition.kind() == criteria.kind())
        .map(configurations::describe)
        .toList();
  }
}
