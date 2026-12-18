package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;

/**
 * Adds a provider or changes a stored one.
 */
public interface SaveProviderUseCase {

  /**
   * Checks the configuration, stores it and stores the key if one is given.
   *
   * @param command the configuration and whether it is new
   * @return the stored configuration without the key
   * @throws dev.localllm.harness.application.exception.InvalidProviderDefinitionException if the
   *     configuration cannot be used
   * @throws dev.localllm.harness.application.exception.ProviderAlreadyExistsException if a new
   *     provider takes the id of a stored one
   * @throws dev.localllm.harness.application.exception.ProviderNotFoundException if the changed
   *     provider is not configured
   * @throws dev.localllm.harness.application.exception.ReadOnlyProviderException if the changed
   *     provider comes from the environment
   */
  ProviderDefinitionResult execute(SaveProviderCommand command);
}
