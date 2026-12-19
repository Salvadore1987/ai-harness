package dev.localllm.harness.application.dto.result;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;

/**
 * A provider configuration as shown to the user: never the key, only whether there is one and its
 * last characters.
 *
 * @param provider id of the provider
 * @param displayName name for people
 * @param kind protocol
 * @param preset preset it was created from; {@code null} for an environment provider
 * @param baseUrl address of the API
 * @param defaultModel model of a new session
 * @param models known models, of the preset and of the provider
 * @param headers additional HTTP headers
 * @param fallbackContextLength context window of an unknown model; {@code null} for the default
 * @param options values of the options of the kind in effect, by option name
 * @param source where the configuration comes from
 * @param hasKey whether an API key is configured
 * @param keyHint last four characters of the key; empty if there is no key or it is short
 * @param overrides values the user set; {@code null} for an environment provider
 */
public record ProviderDefinitionResult(
    ProviderId provider,
    String displayName,
    ProviderKind kind,
    @Nullable String preset,
    URI baseUrl,
    String defaultModel,
    List<ProviderModelResult> models,
    Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    Map<String, String> options,
    ProviderSource source,
    boolean hasKey,
    String keyHint,
    @Nullable ProviderOverridesResult overrides) {
}
