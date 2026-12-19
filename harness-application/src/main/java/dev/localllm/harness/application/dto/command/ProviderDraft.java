package dev.localllm.harness.application.dto.command;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.Secret;

/**
 * A provider configuration as the user entered it; empty fields take the values of the preset.
 *
 * @param provider id of the provider
 * @param preset id of the preset the provider is created from
 * @param displayName name for people; {@code null} for the name of the preset
 * @param baseUrl address of the API; {@code null} for the address of the preset
 * @param defaultModel model of a new session; {@code null} for the model of the preset
 * @param models models with their context windows
 * @param headers additional HTTP headers
 * @param fallbackContextLength context window of an unknown model; {@code null} for the default
 * @param options values of the options of the kind, by option name; {@code null} to keep those
 *     of the stored provider
 * @param apiKey API key; {@code null} to keep the stored one
 */
public record ProviderDraft(
    ProviderId provider,
    String preset,
    @Nullable String displayName,
    @Nullable URI baseUrl,
    @Nullable String defaultModel,
    List<ProviderModel> models,
    Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    @Nullable Map<String, String> options,
    @Nullable Secret apiKey) {
}
