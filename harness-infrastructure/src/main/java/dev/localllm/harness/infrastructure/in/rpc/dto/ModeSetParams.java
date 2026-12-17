package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code mode.set}.
 *
 * @param mode {@code chat} or {@code agent}
 */
public record ModeSetParams(@Nullable String mode) {
}
