package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Estimated fill level of the context window.
 *
 * @param usedTokens estimated tokens of the next request without the new message
 * @param budgetTokens context window of the model
 * @param percent used share of the window, rounded down
 * @param sections how the used tokens split between the system prompt sections and the history
 * @param instructions rules files in the system prompt
 * @param engine what the agent engine reported with the last turn; {@code null} if the numbers
 *     are an estimate of the harness
 */
public record ContextUsageResult(
    int usedTokens,
    int budgetTokens,
    int percent,
    List<ContextSectionResult> sections,
    List<InstructionFileResult> instructions,
    @Nullable EngineUsageResult engine) {
}
