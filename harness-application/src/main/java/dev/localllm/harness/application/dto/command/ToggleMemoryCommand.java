package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.SessionId;

/**
 * Switches the long-term memory of a session.
 *
 * @param sessionId session
 * @param enabled whether the session uses the memory
 */
public record ToggleMemoryCommand(SessionId sessionId, boolean enabled) {
}
