package dev.localllm.harness.infrastructure.out.provider.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A provider in {@code providers.json}, without its key. Fields are nullable because the file can
 * be edited by hand; an entry that cannot be read is skipped but kept in the file.
 *
 * @param id id of the provider
 * @param displayName name for people
 * @param kind protocol, such as {@code ANTHROPIC}
 * @param preset preset the provider was created from
 * @param baseUrl address of the API
 * @param defaultModel model of a new session
 * @param models known models
 * @param headers additional HTTP headers in their order
 * @param fallbackContextLength context window of an unknown model
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StoredProvider(
    @Nullable String id,
    @Nullable String displayName,
    @Nullable String kind,
    @Nullable String preset,
    @Nullable String baseUrl,
    @Nullable String defaultModel,
    @Nullable List<StoredProviderModel> models,
    @Nullable Map<String, String> headers,
    @Nullable Integer fallbackContextLength) {
}
