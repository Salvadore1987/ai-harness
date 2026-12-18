package dev.localllm.harness.application.model;

/**
 * State of an LLM provider in this run.
 *
 * @param provider id of the provider
 * @param kind protocol the provider speaks
 * @param displayName name of the provider for people, such as {@code Claude API}
 * @param available whether requests can be sent to it, for example whether its API key is set
 * @param defaultModel model a new session of this provider starts with
 */
public record ProviderInfo(
    ProviderId provider,
    ProviderKind kind,
    String displayName,
    boolean available,
    String defaultModel) {
}
