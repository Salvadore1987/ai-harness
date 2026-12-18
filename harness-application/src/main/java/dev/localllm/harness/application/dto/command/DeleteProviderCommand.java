package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.ProviderId;

/**
 * Removes a stored provider.
 *
 * @param provider provider to remove
 * @param activeProvider provider of the current session, which cannot be removed
 */
public record DeleteProviderCommand(ProviderId provider, ProviderId activeProvider) {
}
