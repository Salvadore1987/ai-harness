package dev.localllm.harness.application.dto.command;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.SessionId;

/**
 * Deletes one stored session.
 *
 * @param sessionId session to delete
 * @param currentSessionId session in use, which cannot be deleted; {@code null} if none
 */
public record DeleteSessionCommand(SessionId sessionId, @Nullable SessionId currentSessionId) {
}
