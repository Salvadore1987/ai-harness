package dev.localllm.harness.application.dto.query;

import dev.localllm.harness.application.model.SessionId;

/**
 * Selects the session whose history is read.
 *
 * @param sessionId stored session
 */
public record SessionHistoryCriteria(SessionId sessionId) {
}
