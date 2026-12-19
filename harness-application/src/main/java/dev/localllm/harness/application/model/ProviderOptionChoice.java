package dev.localllm.harness.application.model;

/**
 * A value of a {@link ProviderOptionType#CHOICE} option.
 *
 * @param value the value as stored and as the module reads it, such as {@code api-key}
 * @param requiresKey whether the provider needs an API key while this value is chosen
 */
public record ProviderOptionChoice(String value, boolean requiresKey) {
}
