package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code provider.delete}.
 *
 * @param provider id of the stored provider to remove
 */
public record ProviderDeleteParams(@Nullable String provider) {
}
