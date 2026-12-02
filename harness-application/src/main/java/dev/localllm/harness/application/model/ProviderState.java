package dev.localllm.harness.application.model;

/**
 * Provider data of an assistant message that the harness stores and returns to the provider
 * unchanged, for example the signed thinking blocks of a Claude answer.
 *
 * <p>The core never reads {@link #data()}: only the adapter of {@link #provider()} understands
 * it, and adapters of other providers ignore it.
 *
 * @param provider provider that produced the data
 * @param data opaque text written and read by the adapter of the provider
 */
public record ProviderState(LlmProvider provider, String data) {
}
