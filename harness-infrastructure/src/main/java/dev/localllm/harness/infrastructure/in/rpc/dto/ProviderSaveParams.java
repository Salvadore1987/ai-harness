package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code provider.save}.
 *
 * @param mode {@code create} for a new provider, {@code update} for a stored one
 * @param draft the configuration as entered
 */
public record ProviderSaveParams(@Nullable String mode, @Nullable ProviderDraftDto draft) {
}
