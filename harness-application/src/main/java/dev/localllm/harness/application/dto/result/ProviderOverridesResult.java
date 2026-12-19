package dev.localllm.harness.application.dto.result;

import java.net.URI;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Values the user set for a stored provider; an empty one follows the preset. A form that edits
 * the provider starts from these, so that saving it unchanged does not copy the preset values.
 *
 * @param displayName own name; {@code null} for the preset name
 * @param baseUrl own address; {@code null} for the preset address
 * @param defaultModel own default model; {@code null} for the preset model
 * @param models own models
 */
public record ProviderOverridesResult(
    @Nullable String displayName,
    @Nullable URI baseUrl,
    @Nullable String defaultModel,
    List<ProviderModelResult> models) {
}
