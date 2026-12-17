package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code answer.save}.
 *
 * @param path file to write, relative to the session directory or absolute
 * @param skipCurrentTurn whether to skip the answer of the running turn; {@code false} when absent
 */
public record AnswerSaveParams(@Nullable String path, @Nullable Boolean skipCurrentTurn) {
}
