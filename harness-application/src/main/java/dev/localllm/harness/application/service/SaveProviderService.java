package dev.localllm.harness.application.service;

import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.application.port.out.SecretStorePort;

/**
 * Stores a new or changed provider; a change without a key keeps the stored one, and a stored
 * provider may take the id of an environment one, which it then replaces.
 */
public class SaveProviderService implements SaveProviderUseCase {

  private final ProviderConfigurations configurations;
  private final ProviderDefinitionPort definitionPort;
  private final SecretStorePort secretStorePort;

  /**
   * Creates the service.
   *
   * @param configurations rules of the configurations
   * @param definitionPort stores the configuration
   * @param secretStorePort stores the key
   */
  public SaveProviderService(ProviderConfigurations configurations,
      ProviderDefinitionPort definitionPort, SecretStorePort secretStorePort) {
    this.configurations = configurations;
    this.definitionPort = definitionPort;
    this.secretStorePort = secretStorePort;
  }

  @Override
  public ProviderDefinitionResult execute(SaveProviderCommand command) {
    ProviderDraft draft = command.draft();
    ProviderDefinition definition = configurations.define(draft);
    Optional<ProviderDefinition> stored = definitionPort.find(draft.provider());
    @Nullable Secret key = switch (command.mode()) {
      case CREATE -> {
        if (stored.isPresent()) {
          throw new ProviderAlreadyExistsException(draft.provider());
        }
        yield draft.apiKey();
      }
      case UPDATE -> {
        ProviderDefinition current =
            stored.orElseThrow(() -> configurations.notStored(draft.provider()));
        if (!Objects.equals(current.preset(), definition.preset())) {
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
    definitionPort.save(definition);
    return configurations.describe(definition);
  }
}
