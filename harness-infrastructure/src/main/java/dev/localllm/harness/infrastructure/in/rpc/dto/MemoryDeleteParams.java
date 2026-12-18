package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.delete}.
 *
 * @param id full or short id of the entry
 */
public record MemoryDeleteParams(@Nullable String id) {
}
