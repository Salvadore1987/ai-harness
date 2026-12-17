package dev.localllm.harness.infrastructure.in.rpc;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A request that breaks the protocol: unparsable line, malformed request, unknown method, wrong
 * params, call before {@code initialize} or an incompatible protocol version.
 */
public class RpcProtocolException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final int code;
  private final transient @Nullable JsonNode requestId;

  /**
   * Creates the exception.
   *
   * @param code JSON-RPC error code, one of the {@link RpcProtocol} constants
   * @param message user-facing message
   * @param requestId id of the request if it could be read, for the error response
   */
  public RpcProtocolException(int code, String message, @Nullable JsonNode requestId) {
    super(message);
    this.code = code;
    this.requestId = requestId;
  }

  /**
   * JSON-RPC error code.
   *
   * @return error code
   */
  public int getCode() {
    return code;
  }

  /**
   * Id of the failed request, {@code null} when it could not be read.
   *
   * @return request id
   */
  public @Nullable JsonNode getRequestId() {
    return requestId;
  }
}
