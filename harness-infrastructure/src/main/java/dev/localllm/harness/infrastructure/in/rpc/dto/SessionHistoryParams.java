package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.history}.
 *
 * @param sessionId full session id
 */
public record SessionHistoryParams(@Nullable String sessionId) {
}
