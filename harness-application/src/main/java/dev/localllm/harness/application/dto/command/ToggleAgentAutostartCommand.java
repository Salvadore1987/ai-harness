package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.SessionId;

/**
 * Switches the autostart of the agents of a session.
 *
 * @param sessionId session
 * @param enabled whether agents the model chose start without a question
 */
public record ToggleAgentAutostartCommand(SessionId sessionId, boolean enabled) {
}
