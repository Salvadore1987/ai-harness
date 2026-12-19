package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * A model of a provider configuration or a preset.
 *
 * @param name model name as the API expects it
 * @param contextLength context window in tokens; {@code null} if unknown
 * @param reasoning whether the model reasons and gets a reasoning effort
 */
public record ProviderModelDto(String name, @Nullable Integer contextLength, boolean reasoning) {
}
