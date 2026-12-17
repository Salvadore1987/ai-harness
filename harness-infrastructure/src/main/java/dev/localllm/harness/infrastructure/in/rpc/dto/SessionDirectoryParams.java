package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.list} and {@code session.purge}.
 *
 * @param cwd project directory; the directory of the conversation when absent
 */
public record SessionDirectoryParams(@Nullable String cwd) {
}
