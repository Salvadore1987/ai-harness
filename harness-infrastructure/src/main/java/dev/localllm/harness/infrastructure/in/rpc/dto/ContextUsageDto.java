package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code context.usage}.
 *
 * @param usedTokens estimated tokens of the next request: system prompt and history
 * @param budgetTokens context window of the model
 * @param percent used share of the window
 * @param sections how the used tokens split: {@code base}, {@code instructions}, {@code history}
 * @param instructions {@code INIT.md} files in the system prompt
 */
public record ContextUsageDto(
    int usedTokens,
    int budgetTokens,
    int percent,
    List<ContextSectionDto> sections,
    List<InstructionFileDto> instructions) {
}
