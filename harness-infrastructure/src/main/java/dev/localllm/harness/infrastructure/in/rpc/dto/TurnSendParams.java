package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code turn.send}.
 *
 * @param text user message; {@code @path} mentions attach project files. With a skill it holds
 *     the arguments of the call and may be empty
 * @param skill name of a skill to call; its instructions follow the text
 * @param files absolute paths of text files to attach, from any folder; the turn does not start
 *     if one cannot be read
 */
public record TurnSendParams(
    @Nullable String text, @Nullable String skill, @Nullable List<String> files) {
}
