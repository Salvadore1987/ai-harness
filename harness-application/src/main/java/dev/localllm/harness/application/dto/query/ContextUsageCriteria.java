package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.SessionId;

/**
 * Identifies the context window to measure.
 *
 * @param sessionId session whose history is measured
 * @param workingDirectory directory of the session, which decides the rules files
 * @param mode mode of the next turn, which decides the base prompt
 * @param provider provider of the model
 * @param model model whose context window is the budget
 * @param memoryEnabled whether the long-term memory is in the system prompt
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param toolsSupported whether the model can call tools
 */
public record ContextUsageCriteria(
    SessionId sessionId,
    Path workingDirectory,
    PromptMode mode,
    ProviderId provider,
    String model,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    boolean toolsSupported) {
}
