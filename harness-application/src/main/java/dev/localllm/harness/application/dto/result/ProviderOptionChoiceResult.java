package dev.localllm.harness.application.dto.result;

/**
 * A value of a choice option.
 *
 * @param value the value
 * @param requiresKey whether the provider needs an API key while this value is chosen
 */
public record ProviderOptionChoiceResult(String value, boolean requiresKey) {
}
