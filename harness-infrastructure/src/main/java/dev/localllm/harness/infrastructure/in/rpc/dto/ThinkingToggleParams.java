package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code thinking.toggle}.
 *
 * @param enabled whether thinking is requested
 */
public record ThinkingToggleParams(@Nullable Boolean enabled) {
}
