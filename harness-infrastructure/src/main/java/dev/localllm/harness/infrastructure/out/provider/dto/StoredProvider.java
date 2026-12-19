package dev.localllm.harness.infrastructure.out.provider.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A provider in {@code providers.json}: its preset and the values the user set, never its key. An
 * empty value follows the preset. Fields are nullable because the file can be edited by hand; an
 * entry that cannot be read is skipped but kept in the file, and unknown fields are ignored.
 *
 * @param id id of the provider
 * @param preset preset the provider was created from
 * @param displayName own name
 * @param baseUrl own address of the API
 * @param defaultModel own model of a new session
 * @param models own models and own context windows of preset models
 * @param headers additional HTTP headers in their order
 * @param fallbackContextLength context window of an unknown model
 * @param options own values of the options of the kind, by option name
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record StoredProvider(
    @Nullable String id,
    @Nullable String preset,
    @Nullable String displayName,
    @Nullable String baseUrl,
    @Nullable String defaultModel,
    @Nullable List<StoredProviderModel> models,
    @Nullable Map<String, String> headers,
    @Nullable Integer fallbackContextLength,
    @Nullable Map<String, String> options) {
}
