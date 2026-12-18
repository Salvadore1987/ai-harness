package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.list}.
 *
 * @param cwd directory of a session: the global memory and that of its project; absent for the
 *     whole memory
 */
public record MemoryListParams(@Nullable String cwd) {
}
