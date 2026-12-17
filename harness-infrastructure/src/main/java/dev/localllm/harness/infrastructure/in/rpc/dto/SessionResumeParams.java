package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.resume}.
 *
 * @param cwd project directory, absolute
 * @param reference session id or its unique prefix; the latest session when absent
 */
public record SessionResumeParams(@Nullable String cwd, @Nullable String reference) {
}
