package dev.localllm.harness.application.dto.result;

/**
 * What the agent engine reported about the context with the last turn of the session.
 *
 * @param model model the engine reported
 * @param contextWindow context window of the model
 * @param maxOutputTokens output limit of the model; {@code 0} if not reported
 * @param totalCostUsd cost the engine reported, in US dollars
 */
public record EngineUsageResult(
    String model,
    int contextWindow,
    int maxOutputTokens,
    double totalCostUsd) {
}
