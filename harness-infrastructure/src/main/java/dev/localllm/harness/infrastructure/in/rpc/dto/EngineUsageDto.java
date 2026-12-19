package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Counters the agent engine of the provider reported with the last turn.
 *
 * @param model model the engine ran, such as {@code claude-opus-5-5}
 * @param contextWindow context window of the model in tokens
 * @param maxOutputTokens largest answer of the model in tokens
 * @param totalCostUsd cost of the turns of the session since the start of the harness, in USD
 */
public record EngineUsageDto(
    String model,
    int contextWindow,
    int maxOutputTokens,
    double totalCostUsd) {
}
