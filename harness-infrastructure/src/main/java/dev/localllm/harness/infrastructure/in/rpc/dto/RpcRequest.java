package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A validated JSON-RPC request.
 *
 * @param id request id; {@code null} for a notification, which gets no response
 * @param method method name
 * @param params named parameters, {@code null} when absent
 */
public record RpcRequest(@Nullable JsonNode id, String method, @Nullable JsonNode params) {
}
