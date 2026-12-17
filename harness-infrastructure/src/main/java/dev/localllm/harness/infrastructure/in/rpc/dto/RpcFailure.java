package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Failed JSON-RPC response.
 *
 * @param jsonrpc always {@code 2.0}
 * @param id id of the request, {@code null} when it could not be read
 * @param error what went wrong
 */
public record RpcFailure(String jsonrpc, @Nullable JsonNode id, RpcError error) {
}
