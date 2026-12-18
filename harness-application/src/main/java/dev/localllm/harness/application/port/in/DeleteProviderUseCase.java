package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;

/**
 * Removes a stored provider with its key; its sessions stay.
 */
public interface DeleteProviderUseCase {

  /**
   * Removes the provider and its key.
   *
   * @param command the provider and the one in use
   * @return the removed provider
   * @throws dev.localllm.harness.application.exception.ActiveProviderDeletionException if the
   *     provider is in use
   * @throws dev.localllm.harness.application.exception.ProviderNotFoundException if the provider
   *     is not configured
   * @throws dev.localllm.harness.application.exception.ReadOnlyProviderException if the provider
   *     comes from the environment
   */
  DeletedProviderResult execute(DeleteProviderCommand command);
}
