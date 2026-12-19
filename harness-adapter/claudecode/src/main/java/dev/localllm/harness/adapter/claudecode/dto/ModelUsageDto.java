package dev.localllm.harness.adapter.claudecode.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Usage of one model in the session, from {@code modelUsage} of a {@code result} event.
 *
 * @param contextWindow context window of the model in tokens
 * @param maxOutputTokens output limit of the model
 * @param costUSD cost of the session for this model
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ModelUsageDto(int contextWindow, int maxOutputTokens, double costUSD) {
}
