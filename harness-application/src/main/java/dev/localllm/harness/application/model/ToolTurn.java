package dev.localllm.harness.application.model;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * A turn the model may answer with tool calls.
 *
 * @param sessionId session of the turn
 * @param workingDirectory directory of the session
 * @param provider provider of the model
 * @param model model tag
 * @param text user message
 * @param thinkingEnabled whether thinking is requested
 * @param memoryEnabled whether the session uses the long-term memory
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param userText what the user typed, without attached files and skill instructions: an agent
 *     named there starts without a question
 * @param agentAutostart whether agents the model chose start without a question
 * @param mode mode of the system prompt
 * @param permissionMode what the tools may do without asking the user
 * @param profile what a workflow node or an agent works with, {@code null} for a turn of the user
 */
public record ToolTurn(
    SessionId sessionId,
    Path workingDirectory,
    ProviderId provider,
    String model,
    String text,
    boolean thinkingEnabled,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    String userText,
    boolean agentAutostart,
    PromptMode mode,
    PermissionMode permissionMode,
    @Nullable AgentProfile profile) {
}
