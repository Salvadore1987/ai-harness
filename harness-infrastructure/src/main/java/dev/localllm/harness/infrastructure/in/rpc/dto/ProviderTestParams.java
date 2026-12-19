package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code provider.test}: the configuration to try, stored or not.
 *
 * @param draft the configuration as entered; without a key the stored one is used
 */
public record ProviderTestParams(@Nullable ProviderDraftDto draft) {
}
