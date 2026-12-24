package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;

/**
 * Sends a user message to the agent, which may call tools before answering.
 *
 * @param sessionId session the message belongs to
 * @param workingDirectory directory the tools resolve relative paths against
 * @param provider provider that serves the model
 * @param model model that drives the agent
 * @param text user message text
 * @param thinkingEnabled whether the model is asked to reason before each step
 * @param memoryEnabled whether the long-term memory is in the system prompt
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param permissionMode what the tools may do without asking the user
 * @param userText what the user typed, without attached files and skill instructions: an agent
 *     named there starts without a question
 * @param agentAutostart whether agents the model chose start without a question
 */
public record RunAgentTurnCommand(
    SessionId sessionId,
    Path workingDirectory,
    ProviderId provider,
    String model,
    String text,
    boolean thinkingEnabled,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    PermissionMode permissionMode,
    String userText,
    boolean agentAutostart) {
}
