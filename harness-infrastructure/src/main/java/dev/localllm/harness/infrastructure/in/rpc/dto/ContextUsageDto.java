package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code context.usage}.
 *
 * @param usedTokens estimated tokens of the history
 * @param budgetTokens tokens the history may take
 * @param percent used share of the budget
 */
public record ContextUsageDto(int usedTokens, int budgetTokens, int percent) {
}
