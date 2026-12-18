package dev.localllm.harness.application.dto.result;

/**
 * The memory switch of a session after a change.
 *
 * @param enabled whether the session uses the memory
 */
public record MemoryToggleResult(boolean enabled) {
}
