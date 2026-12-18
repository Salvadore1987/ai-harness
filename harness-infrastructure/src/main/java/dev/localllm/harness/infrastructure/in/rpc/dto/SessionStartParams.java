package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.start}.
 *
 * @param cwd project directory, absolute
 * @param provider {@code ollama} or {@code anthropic}; the current provider when absent
 * @param model model tag; the current model when absent
 * @param mode {@code chat} or {@code agent}; the current mode when absent
 * @param memory whether the session uses the long-term memory; absent for
 *     {@code harness.memory.enabled}
 */
public record SessionStartParams(
    @Nullable String cwd,
    @Nullable String provider,
    @Nullable String model,
    @Nullable String mode,
    @Nullable Boolean memory) {
}
