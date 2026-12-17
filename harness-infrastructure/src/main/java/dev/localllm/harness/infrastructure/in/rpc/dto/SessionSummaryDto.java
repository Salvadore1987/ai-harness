package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A stored session as the client lists it.
 *
 * @param sessionId full session id
 * @param title title, the start of the first message
 * @param provider {@code ollama} or {@code anthropic}
 * @param model model tag of the session
 * @param createdAt creation time, ISO-8601 in UTC
 * @param messageCount number of stored messages
 */
public record SessionSummaryDto(
    String sessionId,
    String title,
    String provider,
    String model,
    String createdAt,
    int messageCount) {
}
