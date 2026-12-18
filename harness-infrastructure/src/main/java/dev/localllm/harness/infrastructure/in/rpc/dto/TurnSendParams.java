package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.send}.
 *
 * @param text user message; {@code @path} mentions attach project files. With a skill it holds
 *     the arguments of the call and may be empty
 * @param skill name of a skill to call; its instructions follow the text
 */
public record TurnSendParams(@Nullable String text, @Nullable String skill) {
}
