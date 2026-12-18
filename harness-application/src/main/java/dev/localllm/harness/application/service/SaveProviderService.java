package dev.localllm.harness.application.service;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.application.port.out.ProviderRegistryPort;
import dev.localllm.harness.application.port.out.SecretStorePort;

/**
 * Stores a new or changed provider as the values that differ from its preset; a change without a
 * key keeps the stored one, and a stored provider may take the id of an environment one, which it
 * then replaces. The saved provider is usable at once, without a restart.
 */
public class SaveProviderService implements SaveProviderUseCase {

  private final ProviderConfigurations configurations;
  private final ProviderDefinitionPort definitionPort;
  private final SecretStorePort secretStorePort;
  private final ProviderRegistryPort registryPort;

  /**
   * Creates the service.
   *
   * @param configurations rules of the configurations
   * @param definitionPort stores the configuration
   * @param secretStorePort stores the key
   * @param registryPort rebuilds the saved provider
   */
  public SaveProviderService(ProviderConfigurations configurations,
      ProviderDefinitionPort definitionPort, SecretStorePort secretStorePort,
      ProviderRegistryPort registryPort) {
    this.configurations = configurations;
    this.definitionPort = definitionPort;
    this.secretStorePort = secretStorePort;
    this.registryPort = registryPort;
  }

  @Override
  public ProviderDefinitionResult execute(SaveProviderCommand command) {
    ProviderDraft draft = command.draft();
    ProviderSettings settings = configurations.settings(draft);
    ProviderDefinition definition = configurations.resolve(settings);
    Optional<ProviderSettings> stored = definitionPort.find(draft.provider());
    @Nullable Secret key = switch (command.mode()) {
      case CREATE -> {
        if (stored.isPresent()) {
          throw new ProviderAlreadyExistsException(draft.provider());
        }
        yield draft.apiKey();
      }
      case UPDATE -> {
        ProviderSettings current =
            stored.orElseThrow(() -> configurations.notStored(draft.provider()));
        if (!current.preset().equals(settings.preset())) {
          throw new InvalidProviderDefinitionException(Problem.PRESET_CHANGED,
              "provider " + draft.provider() + " was created from preset " + current.preset());
        }
        yield draft.apiKey() != null
            ? draft.apiKey() : secretStorePort.find(draft.provider()).orElse(null);
      }
    };
    configurations.requireKey(definition, key);
    // The key goes first: a configuration stored without its key would look broken.
    if (draft.apiKey() != null) {
      secretStorePort.put(draft.provider(), draft.apiKey());
    }
    definitionPort.save(settings);
    registryPort.reload(draft.provider());
    return configurations.describe(definition);
  }
}
