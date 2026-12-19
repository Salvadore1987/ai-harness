package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Values the user set for a stored provider; an edit form starts from these, so that an
 * unchanged value keeps following the preset.
 *
 * @param displayName own name; {@code null} for the preset name
 * @param baseUrl own address; {@code null} for the preset address
 * @param defaultModel own default model; {@code null} for the preset model
 * @param models own models
 * @param options own values of the options of the kind
 */
public record ProviderOverridesDto(
    @Nullable String displayName,
    @Nullable String baseUrl,
    @Nullable String defaultModel,
    List<ProviderModelDto> models,
    Map<String, String> options) {
}
