package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code memory.toggle}.
 *
 * @param enabled whether the current session uses the long-term memory
 */
public record MemoryToggleDto(boolean enabled) {
}
