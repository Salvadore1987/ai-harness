package dev.localllm.harness.application.dto.result;

import java.util.List;

/**
 * Estimated fill level of the context window.
 *
 * @param usedTokens estimated tokens of the next request without the new message
 * @param budgetTokens context window of the model
 * @param percent used share of the window, rounded down
 * @param sections how the used tokens split between the system prompt sections and the history
 * @param instructions rules files in the system prompt
 */
public record ContextUsageResult(
    int usedTokens,
    int budgetTokens,
    int percent,
    List<ContextSectionResult> sections,
    List<InstructionFileResult> instructions) {
}
