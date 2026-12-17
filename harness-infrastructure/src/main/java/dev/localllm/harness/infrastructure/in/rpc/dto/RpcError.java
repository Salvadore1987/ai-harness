package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Error object of a failed response.
 *
 * @param code JSON-RPC code or the six-digit harness code as a number
 * @param message user-facing message in Russian
 * @param data harness code as text, absent for protocol errors
 */
public record RpcError(
    int code,
    String message,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable RpcErrorData data) {
}
