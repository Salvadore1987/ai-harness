package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.update}.
 *
 * @param id full or short id of the entry
 * @param text new text
 */
public record MemoryUpdateParams(@Nullable String id, @Nullable String text) {
}
