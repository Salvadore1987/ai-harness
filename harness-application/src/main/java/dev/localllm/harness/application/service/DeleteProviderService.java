package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.exception.ActiveProviderDeletionException;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.DeleteProviderUseCase;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.application.port.out.ProviderRegistryPort;
import dev.localllm.harness.application.port.out.SecretStorePort;

/**
 * Removes a stored provider that is not in use, with its key; its sessions stay and can be
 * continued once a provider with the same id is added again.
 */
public class DeleteProviderService implements DeleteProviderUseCase {

  private final ProviderConfigurations configurations;
  private final ProviderDefinitionPort definitionPort;
  private final SecretStorePort secretStorePort;
  private final ProviderRegistryPort registryPort;
  private final ProviderConfigurationMapper mapper;

  /**
   * Creates the service.
   *
   * @param configurations tells a missing provider from an environment one
   * @param definitionPort removes the configuration
   * @param secretStorePort removes the key
   * @param registryPort drops the provider, or brings back the environment one with its id
   * @param mapper describes the removal
   */
  public DeleteProviderService(ProviderConfigurations configurations,
      ProviderDefinitionPort definitionPort, SecretStorePort secretStorePort,
      ProviderRegistryPort registryPort, ProviderConfigurationMapper mapper) {
    this.configurations = configurations;
    this.definitionPort = definitionPort;
    this.secretStorePort = secretStorePort;
    this.registryPort = registryPort;
    this.mapper = mapper;
  }

  @Override
  public DeletedProviderResult execute(DeleteProviderCommand command) {
    ProviderId provider = command.provider();
    if (definitionPort.find(provider).isEmpty()) {
      throw configurations.notStored(provider);
    }
    if (provider.equals(command.activeProvider())) {
      throw new ActiveProviderDeletionException(provider);
    }
    definitionPort.delete(provider);
    secretStorePort.delete(provider);
    registryPort.reload(provider);
    return mapper.toDeletedResult(provider, configurations.inEnvironment(provider));
  }
}
