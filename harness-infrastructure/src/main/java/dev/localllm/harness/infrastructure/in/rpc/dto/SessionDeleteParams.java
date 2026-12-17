package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.delete}.
 *
 * @param sessionId full id of the session to delete
 */
public record SessionDeleteParams(@Nullable String sessionId) {
}
