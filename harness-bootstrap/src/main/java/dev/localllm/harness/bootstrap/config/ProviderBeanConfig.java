package dev.localllm.harness.bootstrap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.port.in.DeleteProviderUseCase;
import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.application.port.in.TestProviderUseCase;
import dev.localllm.harness.application.port.out.EnvironmentProvidersPort;
import dev.localllm.harness.application.port.out.ProviderConnectionPort;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.application.port.out.ProviderPresetPort;
import dev.localllm.harness.application.port.out.ProviderRegistryPort;
import dev.localllm.harness.application.port.out.SecretStorePort;
import dev.localllm.harness.application.service.DeleteProviderService;
import dev.localllm.harness.application.service.ListProviderDefinitionsQueryService;
import dev.localllm.harness.application.service.ListProviderPresetsQueryService;
import dev.localllm.harness.application.service.ProviderConfigurations;
import dev.localllm.harness.application.service.SaveProviderService;
import dev.localllm.harness.application.service.TestProviderService;

/**
 * Wires the provider configurations of the core: which providers are in effect and the use cases
 * that add, change, remove and try them.
 */
@Configuration(proxyBeanMethods = false)
public class ProviderBeanConfig {

  /**
   * Rules of the provider configurations, also read by the provider registry.
   *
   * @param definitionPort stored providers
   * @param environmentPort providers of the environment
   * @param secretStorePort keys of the stored providers
   * @param presetPort presets of the provider modules
   * @param mapper builds configurations and their descriptions
   * @return the rules
   */
  @Bean
  public ProviderConfigurations providerConfigurations(ProviderDefinitionPort definitionPort,
      EnvironmentProvidersPort environmentPort, SecretStorePort secretStorePort,
      ProviderPresetPort presetPort, ProviderConfigurationMapper mapper) {
    return new ProviderConfigurations(
        definitionPort, environmentPort, secretStorePort, presetPort, mapper);
  }

  /**
   * Configured providers query.
   *
   * @param configurations the providers in effect
   * @return the query
   */
  @Bean
  public ListProviderDefinitionsQuery listProviderDefinitionsQuery(
      ProviderConfigurations configurations) {
    return new ListProviderDefinitionsQueryService(configurations);
  }

  /**
   * Presets query.
   *
   * @param presetPort presets of the provider modules
   * @param mapper describes the presets
   * @return the query
   */
  @Bean
  public ListProviderPresetsQuery listProviderPresetsQuery(
      ProviderPresetPort presetPort, ProviderConfigurationMapper mapper) {
    return new ListProviderPresetsQueryService(presetPort, mapper);
  }

  /**
   * Provider save use case.
   *
   * @param configurations rules of the configurations
   * @param definitionPort stores the configuration
   * @param secretStorePort stores the key
   * @param registryPort rebuilds the saved provider
   * @return the use case
   */
  @Bean
  public SaveProviderUseCase saveProviderUseCase(ProviderConfigurations configurations,
      ProviderDefinitionPort definitionPort, SecretStorePort secretStorePort,
      ProviderRegistryPort registryPort) {
    return new SaveProviderService(configurations, definitionPort, secretStorePort, registryPort);
  }

  /**
   * Provider removal use case.
   *
   * @param configurations rules of the configurations
   * @param definitionPort removes the configuration
   * @param secretStorePort removes the key
   * @param registryPort drops the provider
   * @param mapper describes the removal
   * @return the use case
   */
  @Bean
  public DeleteProviderUseCase deleteProviderUseCase(ProviderConfigurations configurations,
      ProviderDefinitionPort definitionPort, SecretStorePort secretStorePort,
      ProviderRegistryPort registryPort, ProviderConfigurationMapper mapper) {
    return new DeleteProviderService(
        configurations, definitionPort, secretStorePort, registryPort, mapper);
  }

  /**
   * Connection check use case.
   *
   * @param configurations checks the configuration and finds the configured key
   * @param connectionPort talks to the provider
   * @param mapper describes the outcome
   * @return the use case
   */
  @Bean
  public TestProviderUseCase testProviderUseCase(ProviderConfigurations configurations,
      ProviderConnectionPort connectionPort, ProviderConfigurationMapper mapper) {
    return new TestProviderService(configurations, connectionPort, mapper);
  }
}
