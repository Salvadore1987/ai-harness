package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A preset a provider can be created from.
 *
 * @param id preset id, also the suggested provider id
 * @param displayName name of the provider
 * @param kind {@code ollama}, {@code anthropic} or {@code openai-compatible}
 * @param baseUrl address of the API; {@code null} if the user enters it
 * @param defaultModel model of a new session; {@code null} if the user enters it
 * @param keyRequired whether an API key is required
 * @param keysPage page where the user creates a key; {@code null} if there is none
 * @param models models with known context windows
 * @param options settings only providers of this kind have
 */
public record ProviderPresetDto(
    String id,
    String displayName,
    String kind,
    @Nullable String baseUrl,
    @Nullable String defaultModel,
    boolean keyRequired,
    @Nullable String keysPage,
    List<ProviderModelDto> models,
    List<ProviderOptionDto> options) {
}
