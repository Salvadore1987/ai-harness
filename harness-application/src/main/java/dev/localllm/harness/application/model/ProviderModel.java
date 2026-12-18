package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A model known to the configuration of a provider or to a preset, with the facts its API may not
 * report.
 *
 * @param name model name as the API expects it, for example {@code gpt-5}
 * @param contextLength context window in tokens; {@code null} if unknown
 * @param reasoning whether the model reasons before answering, so that the request asks for a
 *     reasoning effort
 */
public record ProviderModel(String name, @Nullable Integer contextLength, boolean reasoning) {
}
