package dev.localllm.harness.application.model;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * A turn handed over to an agent engine as a whole.
 *
 * @param sessionId session of the turn
 * @param workingDirectory directory of the session, the tools resolve relative paths against it
 * @param provider provider whose engine runs the turn
 * @param model model of the turn
 * @param mode {@code agent} with the harness tools or {@code chat} without them
 * @param thinkingEnabled whether the model is asked to reason
 * @param systemPrompt system prompt built by the harness, empty if it has no sections
 * @param text user message
 * @param engineState state of the engine stored with the last answer of the provider in this
 *     session, such as the Claude Code {@code session_id}; {@code null} for the first turn
 */
public record AgentEngineRequest(
    SessionId sessionId,
    Path workingDirectory,
    ProviderId provider,
    String model,
    PromptMode mode,
    boolean thinkingEnabled,
    String systemPrompt,
    String text,
    @Nullable ProviderState engineState) {
}
