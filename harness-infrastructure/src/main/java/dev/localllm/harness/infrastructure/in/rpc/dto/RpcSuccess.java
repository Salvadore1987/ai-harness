package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Successful JSON-RPC response.
 *
 * @param jsonrpc always {@code 2.0}
 * @param id id of the request
 * @param result method result
 */
public record RpcSuccess(String jsonrpc, @Nullable JsonNode id, @Nullable Object result) {
}
