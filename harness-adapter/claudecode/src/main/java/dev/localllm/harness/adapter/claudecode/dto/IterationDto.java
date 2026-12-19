package dev.localllm.harness.adapter.claudecode.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Token counters of one model request of a turn.
 *
 * @param inputTokens uncached input tokens
 * @param cacheCreationInputTokens input tokens written to the cache
 * @param cacheReadInputTokens input tokens read from the cache
 * @param outputTokens generated tokens
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IterationDto(
    @JsonProperty("input_tokens") int inputTokens,
    @JsonProperty("cache_creation_input_tokens") int cacheCreationInputTokens,
    @JsonProperty("cache_read_input_tokens") int cacheReadInputTokens,
    @JsonProperty("output_tokens") int outputTokens) {
}
