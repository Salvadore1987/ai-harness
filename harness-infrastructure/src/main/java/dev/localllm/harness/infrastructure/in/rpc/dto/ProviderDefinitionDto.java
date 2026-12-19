package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * A provider configuration: never the key, only whether there is one and its last characters.
 *
 * @param provider provider id
 * @param displayName name for people
 * @param kind {@code ollama}, {@code anthropic} or {@code openai-compatible}
 * @param preset preset it was created from; {@code null} for a provider of the environment
 * @param baseUrl address of the API
 * @param defaultModel model of a new session
 * @param models known models, of the preset and of the provider
 * @param headers additional HTTP headers
 * @param fallbackContextLength window of an unknown model; {@code null} for the default
 * @param options values of the options of the kind in effect, by option name
 * @param source {@code stored} or {@code environment}
 * @param hasKey whether an API key is configured
 * @param keyHint last four characters of the key; empty without a key
 * @param overrides values the user set; {@code null} for a provider of the environment
 */
public record ProviderDefinitionDto(
    String provider,
    String displayName,
    String kind,
    @Nullable String preset,
    String baseUrl,
    String defaultModel,
    List<ProviderModelDto> models,
    Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    Map<String, String> options,
    String source,
    boolean hasKey,
    String keyHint,
    @Nullable ProviderOverridesDto overrides) {
}
