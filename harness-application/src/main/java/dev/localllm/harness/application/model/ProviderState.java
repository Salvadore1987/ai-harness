package dev.localllm.harness.application.model;

/**
 * Provider data of an assistant message that the harness stores and returns to the provider
 * unchanged, for example the signed thinking blocks of a Claude answer.
 *
 * <p>A provider that drives the agent loop itself keeps the state of its engine here, such as
 * the {@code session_id} of Claude Code: the core returns the state of the last answer of the
 * provider with the next turn.
 *
 * <p>The core never reads {@link #data()}: only the adapter of {@link #provider()} understands
 * it, and adapters of other providers ignore it.
 *
 * @param provider provider that produced the data
 * @param data opaque text written and read by the adapter of the provider
 */
public record ProviderState(ProviderId provider, String data) {
}
