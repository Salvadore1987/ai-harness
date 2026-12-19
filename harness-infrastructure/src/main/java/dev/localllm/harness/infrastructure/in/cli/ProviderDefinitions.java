package dev.localllm.harness.infrastructure.in.cli;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ProviderCliMapper;

/**
 * Finds the configuration a command of {@code harness providers} names.
 */
final class ProviderDefinitions {

  private ProviderDefinitions() {
  }

  /**
   * Finds a configuration by id.
   *
   * @param query lists the configurations
   * @param mapper builds the query
   * @param provider id given on the command line; picocli sets it before the command runs
   * @return the configuration
   * @throws ProviderNotFoundException if no provider has the id
   */
  static ProviderDefinitionResult find(ListProviderDefinitionsQuery query,
      ProviderCliMapper mapper, @Nullable ProviderId provider) {
    if (provider == null) {
      throw new IllegalStateException("picocli did not set the provider id");
    }
    return query.execute(mapper.toAllDefinitionsCriteria()).stream()
        .filter(definition -> definition.provider().equals(provider))
        .findFirst()
        .orElseThrow(() -> new ProviderNotFoundException(provider));
  }
}
