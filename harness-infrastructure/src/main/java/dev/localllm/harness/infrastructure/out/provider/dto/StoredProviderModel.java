package dev.localllm.harness.infrastructure.out.provider.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A model of a provider in {@code providers.json}.
 *
 * @param name model name
 * @param contextLength context window in tokens
 * @param reasoning whether the model reasons before answering
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StoredProviderModel(
    @Nullable String name, @Nullable Integer contextLength, boolean reasoning) {
}
