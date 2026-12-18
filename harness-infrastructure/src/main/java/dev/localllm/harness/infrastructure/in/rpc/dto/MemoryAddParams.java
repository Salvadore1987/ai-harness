package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code memory.add}.
 *
 * @param text the fact
 * @param scope {@code global} (default) or {@code project}
 * @param cwd project directory of a project entry; absent for the directory of the connection
 */
public record MemoryAddParams(
    @Nullable String text, @Nullable String scope, @Nullable String cwd) {
}
