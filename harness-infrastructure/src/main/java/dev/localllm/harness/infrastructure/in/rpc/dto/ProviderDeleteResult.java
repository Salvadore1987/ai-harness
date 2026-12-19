package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code provider.delete}.
 *
 * @param provider id of the removed provider
 * @param environmentRestored whether the provider of the environment with this id is used again
 */
public record ProviderDeleteResult(String provider, boolean environmentRestored) {
}
