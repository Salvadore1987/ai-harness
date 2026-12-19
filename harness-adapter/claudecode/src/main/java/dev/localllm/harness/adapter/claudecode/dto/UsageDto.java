package dev.localllm.harness.adapter.claudecode.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Token counters of a {@code result} event, summed over the model requests of the turn.
 *
 * @param inputTokens uncached input tokens
 * @param cacheCreationInputTokens input tokens written to the cache
 * @param cacheReadInputTokens input tokens read from the cache
 * @param outputTokens generated tokens, thinking included
 * @param iterations counters of the model requests; the last one tells how full the context is
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UsageDto(
    @JsonProperty("input_tokens") int inputTokens,
    @JsonProperty("cache_creation_input_tokens") int cacheCreationInputTokens,
    @JsonProperty("cache_read_input_tokens") int cacheReadInputTokens,
    @JsonProperty("output_tokens") int outputTokens,
    @JsonProperty("iterations") @Nullable List<IterationDto> iterations) {
}
