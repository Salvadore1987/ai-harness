package dev.localllm.harness.infrastructure.out.routing;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;
import dev.localllm.harness.application.service.ProviderConfigurations;
import dev.localllm.harness.infrastructure.out.provider.LlmProviderFactories;

/**
 * Creates the providers in effect, stored and of the environment, through the factory of their
 * kind and with the key from where their configuration comes from.
 *
 * <p>A provider whose kind no module serves, or whose key cannot be read, is left out with a
 * warning instead of failing the others; the warning never carries the key.
 */
@Component
public class ConfiguredProviderInstanceLoader implements ProviderInstanceLoader {

  private static final Logger log = LoggerFactory.getLogger(ConfiguredProviderInstanceLoader.class);

  private final ProviderConfigurations configurations;
  private final LlmProviderFactories factories;

  /**
   * Creates the loader.
   *
   * @param configurations the providers in effect and their keys
   * @param factories factories of the provider modules
   */
  public ConfiguredProviderInstanceLoader(
      ProviderConfigurations configurations, LlmProviderFactories factories) {
    this.configurations = configurations;
    this.factories = factories;
  }

  @Override
  public List<LlmProviderAdapters> loadAll() {
    return configurations.all().stream()
        .map(this::create)
        .flatMap(Optional::stream)
        .toList();
  }

  @Override
  public Optional<LlmProviderAdapters> load(ProviderId provider) {
    return configurations.find(provider).flatMap(this::create);
  }

  private Optional<LlmProviderAdapters> create(ProviderDefinition definition) {
    Optional<LlmProviderFactory> factory = factories.find(definition.kind());
    if (factory.isEmpty()) {
      log.warn("Provider {} is left out: no module of this harness serves kind {}",
          definition.provider(), definition.kind());
      return Optional.empty();
    }
    try {
      return Optional.of(factory.get().create(definition, configurations.secret(definition)));
    } catch (RuntimeException e) {
      log.warn("Provider {} is left out: {}", definition.provider(), e.getMessage());
      return Optional.empty();
    }
  }
}
