package dev.localllm.harness.application.model;

/**
 * How full the context of a session is, as its agent engine reported it with the last turn.
 *
 * @param provider provider whose engine ran the turn
 * @param model model the engine reported, such as {@code claude-opus-5-5}
 * @param usedTokens prompt tokens of the last model request, cached ones included
 * @param contextWindow context window of the model
 * @param maxOutputTokens output limit of the model; {@code 0} if not reported
 * @param totalCostUsd cost the engine reported, in US dollars
 */
public record EngineUsage(
    ProviderId provider,
    String model,
    int usedTokens,
    int contextWindow,
    int maxOutputTokens,
    double totalCostUsd) {
}
