package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Conversation state as the client shows it.
 *
 * @param sessionId current session, {@code null} before the first one
 * @param title session title, {@code null} until the first message
 * @param cwd working directory of the session
 * @param provider {@code ollama} or {@code anthropic}
 * @param model model tag
 * @param mode {@code chat}, {@code plan}, {@code manual}, {@code accept-edits} or {@code auto}
 * @param thinkingEnabled whether thinking is requested
 * @param thinkingSupported whether the model can think
 * @param toolsSupported whether the model can call tools
 * @param memoryEnabled whether the session uses the long-term memory
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param agentAutostart whether agents the model chose start without a question
 */
public record SessionStateDto(
    @Nullable String sessionId,
    @Nullable String title,
    String cwd,
    String provider,
    String model,
    String mode,
    boolean thinkingEnabled,
    boolean thinkingSupported,
    boolean toolsSupported,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    boolean agentAutostart) {
}
