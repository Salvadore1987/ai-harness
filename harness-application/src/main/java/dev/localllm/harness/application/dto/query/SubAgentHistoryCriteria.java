package dev.localllm.harness.application.dto.query;

import dev.localllm.harness.application.model.SessionId;

/**
 * Selects the agent whose work is read.
 *
 * @param sessionId stored chat that ran the agent
 * @param callId id of the {@code agent_run} call
 */
public record SubAgentHistoryCriteria(SessionId sessionId, String callId) {
}
