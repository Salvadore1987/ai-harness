package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code mode.set}.
 *
 * @param mode {@code chat}, {@code plan}, {@code manual}, {@code accept-edits} or {@code auto};
 *     {@code agent} is {@code auto}
 */
public record ModeSetParams(@Nullable String mode) {
}
