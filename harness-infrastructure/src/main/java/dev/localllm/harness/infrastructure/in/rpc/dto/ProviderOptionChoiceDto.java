package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * An allowed value of a choice option.
 *
 * @param value the value
 * @param requiresKey whether a provider with this value needs an API key
 */
public record ProviderOptionChoiceDto(String value, boolean requiresKey) {
}
