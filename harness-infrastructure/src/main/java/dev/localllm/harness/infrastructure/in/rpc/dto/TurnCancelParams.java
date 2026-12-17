package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.cancel}.
 *
 * @param turnId the turn to stop
 */
public record TurnCancelParams(@Nullable String turnId) {
}
