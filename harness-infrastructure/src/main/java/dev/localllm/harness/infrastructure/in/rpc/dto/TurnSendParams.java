package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.send}.
 *
 * @param text user message; {@code @path} mentions attach project files
 */
public record TurnSendParams(@Nullable String text) {
}
