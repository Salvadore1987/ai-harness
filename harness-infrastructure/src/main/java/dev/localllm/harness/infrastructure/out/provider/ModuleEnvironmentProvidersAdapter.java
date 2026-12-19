package dev.localllm.harness.infrastructure.out.provider;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.EnvironmentProvidersPort;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * The providers the provider modules build from the environment variables and their settings,
 * such as {@code ollama} and {@code anthropic}.
 */
@Component
public class ModuleEnvironmentProvidersAdapter implements EnvironmentProvidersPort {

  private final LlmProviderFactories factories;

  /**
   * Creates the adapter.
   *
   * @param factories factories of the provider modules
   */
  public ModuleEnvironmentProvidersAdapter(LlmProviderFactories factories) {
    this.factories = factories;
  }

  @Override
  public List<ProviderDefinition> findAll() {
    return factories.all().stream()
        .map(LlmProviderFactory::environmentProvider)
        .flatMap(Optional::stream)
        .toList();
  }

  @Override
  public Optional<Secret> findSecret(ProviderId provider) {
    return factories.all().stream()
        .filter(factory -> factory.environmentProvider()
            .map(definition -> definition.provider().equals(provider))
            .orElse(false))
        .findFirst()
        .flatMap(LlmProviderFactory::environmentSecret);
  }
}
