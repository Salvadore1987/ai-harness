package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.SessionId;

/**
 * Adds the questions and answers of a session to the global collection of saved conversations.
 *
 * @param sessionId the session
 */
public record AddSessionToKnowledgeCommand(SessionId sessionId) {
}
