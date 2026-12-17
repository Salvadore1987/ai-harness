package dev.localllm.harness.infrastructure.in.rpc.mapper;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcErrorData;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcFailure;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcNotification;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcSuccess;

/**
 * Wraps results and errors into JSON-RPC 2.0 responses, and params into notifications.
 */
@Mapper
public interface RpcEnvelopeMapper {

  /**
   * Builds a successful response.
   *
   * @param id id of the request
   * @param result method result
   * @return response
   */
  @Mapping(target = "jsonrpc", constant = RpcProtocol.JSONRPC)
  @Mapping(target = "id", source = "id")
  @Mapping(target = "result", source = "result")
  RpcSuccess toSuccess(@Nullable JsonNode id, @Nullable Object result);

  /**
   * Builds a failed response.
   *
   * @param id id of the request, {@code null} when unknown
   * @param error what went wrong
   * @return response
   */
  @Mapping(target = "jsonrpc", constant = RpcProtocol.JSONRPC)
  @Mapping(target = "id", source = "id")
  @Mapping(target = "error", source = "error")
  RpcFailure toFailure(@Nullable JsonNode id, RpcError error);

  /**
   * Builds an error object.
   *
   * @param code JSON-RPC or harness code
   * @param message user-facing message
   * @param harnessCode six-digit harness code, {@code null} for protocol errors
   * @return error object
   */
  @Mapping(target = "code", source = "code")
  @Mapping(target = "message", source = "message")
  @Mapping(target = "data", source = "harnessCode")
  RpcError toError(int code, String message, @Nullable String harnessCode);

  /**
   * Wraps the harness code.
   *
   * @param harnessCode six-digit harness code
   * @return error data
   */
  @Mapping(target = "harnessCode", source = "harnessCode")
  RpcErrorData toErrorData(String harnessCode);

  /**
   * Builds a notification.
   *
   * @param method notification name
   * @param params notification params
   * @return notification
   */
  @Mapping(target = "jsonrpc", constant = RpcProtocol.JSONRPC)
  @Mapping(target = "method", source = "method")
  @Mapping(target = "params", source = "params")
  RpcNotification toNotification(String method, Object params);
}
