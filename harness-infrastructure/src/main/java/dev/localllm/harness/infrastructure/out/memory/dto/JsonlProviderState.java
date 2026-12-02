package dev.localllm.harness.infrastructure.out.memory.dto;

/**
 * Provider data stored with an assistant message, such as the signed thinking blocks of a Claude
 * answer.
 *
 * @param provider provider that produced the data, for example {@code ANTHROPIC}
 * @param data opaque text owned by the adapter of the provider
 */
public record JsonlProviderState(String provider, String data) {
}
