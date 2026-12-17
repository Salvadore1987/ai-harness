package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A provider as the client shows it.
 *
 * @param provider {@code ollama} or {@code anthropic}
 * @param available whether it can be used now
 * @param active whether it is the provider of the conversation
 * @param defaultModel model a new session of this provider starts with
 */
public record ProviderSummaryDto(
    String provider, boolean available, boolean active, String defaultModel) {
}
