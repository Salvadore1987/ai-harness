package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code initialize}.
 *
 * @param protocolVersion protocol version the client speaks
 * @param client client name and version, for the log
 */
public record InitializeParams(@Nullable String protocolVersion, @Nullable String client) {
}
