package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code provider.definitions.list} and {@code provider.presets.list}.
 *
 * @param kind only this protocol; {@code null} for all
 */
public record ProviderKindParams(@Nullable String kind) {
}
