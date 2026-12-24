package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;

/**
 * Sends a user message and streams the model answer.
 *
 * @param sessionId session the message belongs to
 * @param workingDirectory directory the session works in, stored with the session metadata
 * @param provider provider that serves the model
 * @param model model that generates the answer
 * @param text user message text
 * @param thinkingEnabled whether the model is asked to reason before answering
 * @param memoryEnabled whether the long-term memory is in the system prompt
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param toolsSupported whether the model can call tools: then the context tools are offered
 * @param userText what the user typed, without attached files and skill instructions: an agent
 *     named there starts without a question
 * @param agentAutostart whether agents the model chose start without a question
 */
public record SendMessageCommand(
    SessionId sessionId,
    Path workingDirectory,
    ProviderId provider,
    String model,
    String text,
    boolean thinkingEnabled,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    boolean toolsSupported,
    String userText,
    boolean agentAutostart) {
}
