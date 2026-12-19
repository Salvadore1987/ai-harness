package dev.localllm.harness.application.dto.result;

import org.jspecify.annotations.Nullable;

/**
 * A model known to a provider configuration or a preset.
 *
 * @param name model name
 * @param contextLength context window in tokens; {@code null} if unknown
 * @param reasoning whether the model reasons before answering
 */
public record ProviderModelResult(String name, @Nullable Integer contextLength,
    boolean reasoning) {
}
