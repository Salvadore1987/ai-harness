package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.export}.
 *
 * @param cwd directory of a session: the global memory and that of its project; absent for the
 *     whole memory
 * @param path file to write; absent for no file, a relative path is resolved against
 *     {@code cwd} or the directory of the connection
 */
public record MemoryExportParams(@Nullable String cwd, @Nullable String path) {
}
