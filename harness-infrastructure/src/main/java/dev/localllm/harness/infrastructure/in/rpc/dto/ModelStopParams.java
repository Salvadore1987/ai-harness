package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code model.stop}.
 *
 * @param target model name or process id
 */
public record ModelStopParams(@Nullable String target) {
}
