package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of the {@code provider.changed} notification: the list of providers changed.
 *
 * @param provider id of the provider saved or removed
 * @param action {@code saved} or {@code deleted}
 */
public record ProviderChangedParams(String provider, String action) {
}
