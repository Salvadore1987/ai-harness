package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A provider as the client shows it.
 *
 * @param provider provider id, such as {@code ollama} or {@code work-deepseek}
 * @param kind {@code ollama}, {@code anthropic} or {@code openai-compatible}
 * @param displayName name for people
 * @param available whether it can be used now
 * @param active whether it is the provider of the conversation
 * @param defaultModel model a new session of this provider starts with
 */
public record ProviderSummaryDto(
    String provider, String kind, String displayName, boolean available, boolean active,
    String defaultModel) {
}
