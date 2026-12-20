package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.SessionId;

/**
 * Switches the knowledge base of a session.
 *
 * @param sessionId session
 * @param enabled whether the session searches the knowledge base
 */
public record ToggleKnowledgeCommand(SessionId sessionId, boolean enabled) {
}
