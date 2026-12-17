package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of the list methods: {@code model.list}, {@code model.running}, {@code tools.list}.
 *
 * @param prefix only names that start with it; every name when absent
 */
public record PrefixParams(@Nullable String prefix) {
}
