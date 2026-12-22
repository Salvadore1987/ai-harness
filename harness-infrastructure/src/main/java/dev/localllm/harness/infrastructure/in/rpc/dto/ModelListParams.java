package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code model.list}.
 *
 * @param prefix only names that start with it; every name when absent
 * @param provider provider whose models are listed; the provider of the conversation when absent
 */
public record ModelListParams(@Nullable String prefix, @Nullable String provider) {
}
