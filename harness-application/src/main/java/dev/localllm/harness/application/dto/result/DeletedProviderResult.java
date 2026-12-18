package dev.localllm.harness.application.dto.result;

import dev.localllm.harness.application.model.ProviderId;

/**
 * A removed provider.
 *
 * @param provider id of the removed provider
 * @param environmentRestored whether a provider of the environment with the same id is used again
 */
public record DeletedProviderResult(ProviderId provider, boolean environmentRestored) {
}
