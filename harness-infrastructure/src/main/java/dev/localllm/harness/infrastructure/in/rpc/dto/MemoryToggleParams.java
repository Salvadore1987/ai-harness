package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.toggle}.
 *
 * @param enabled whether the current session uses the long-term memory
 */
public record MemoryToggleParams(@Nullable Boolean enabled) {
}
