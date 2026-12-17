package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code model.switch}.
 *
 * @param model model tag
 */
public record ModelSwitchParams(@Nullable String model) {
}
