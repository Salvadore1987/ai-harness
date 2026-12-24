package dev.localllm.harness.application.dto.result;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;

/**
 * A stored session as shown to the user.
 *
 * @param sessionId identifier of the session
 * @param title beginning of the first user message
 * @param provider provider of the session
 * @param model model of the first turn
 * @param createdAt time of the first turn
 * @param messageCount number of stored messages
 * @param memoryEnabled stored memory switch; filled only when the session is resumed, and
 *     {@code null} for a session that never stored it, which then gets the global default
 * @param knowledgeEnabled stored knowledge base switch, filled like {@code memoryEnabled}
 * @param agentAutostart stored autostart switch of the agents, filled like {@code memoryEnabled}
 */
public record SessionSummaryResult(
    SessionId sessionId,
    String title,
    ProviderId provider,
    String model,
    Instant createdAt,
    int messageCount,
    @Nullable Boolean memoryEnabled,
    @Nullable Boolean knowledgeEnabled,
    @Nullable Boolean agentAutostart) {
}
