package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * JSON-RPC notification from the harness: no {@code id}, no response.
 *
 * @param jsonrpc always {@code 2.0}
 * @param method notification name, such as {@code turn.content}
 * @param params notification params
 */
public record RpcNotification(String jsonrpc, String method, Object params) {
}
