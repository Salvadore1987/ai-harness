package dev.localllm.harness.infrastructure.in.rpc.handlers;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;

/**
 * Turns a failure into a JSON-RPC error object and writes it to the log.
 *
 * <p>The code is the protocol code of an {@link RpcProtocolException}, the six-digit code of a
 * {@link HarnessException} as a number, or {@value RpcProtocol#UNEXPECTED_CODE} for anything
 * else. Harness errors also carry their code as text in {@code data.harnessCode}.
 */
@Component
public class RpcErrorReporter {

  private static final Logger log = LoggerFactory.getLogger(RpcErrorReporter.class);

  private final List<RpcExceptionHandler> handlers;
  private final RpcEnvelopeMapper mapper;

  /**
   * Creates the reporter.
   *
   * @param handlers handlers in their {@code @Order}, the fallback last
   * @param mapper builds the error object
   */
  public RpcErrorReporter(List<RpcExceptionHandler> handlers, RpcEnvelopeMapper mapper) {
    this.handlers = List.copyOf(handlers);
    this.mapper = mapper;
  }

  /**
   * Describes the failure for the client.
   *
   * @param error the failure
   * @return error object
   */
  public RpcError toError(Throwable error) {
    String message = handlers.stream()
        .filter(handler -> handler.supports(error))
        .findFirst()
        .map(handler -> handler.describe(error))
        .orElseGet(() -> String.valueOf(error.getMessage()));
    if (error instanceof RpcProtocolException protocol) {
      log.info("RPC protocol error {}: {}", protocol.getCode(), protocol.getMessage());
      return mapper.toError(protocol.getCode(), message, null);
    }
    if (error instanceof HarnessException harness) {
      log.info("Harness error {}: {}", harness.getCode(), harness.getMessage());
      return mapper.toError(Integer.parseInt(harness.getCode()), message, harness.getCode());
    }
    log.error("Unexpected error", error);
    return mapper.toError(
        Integer.parseInt(RpcProtocol.UNEXPECTED_CODE), message, RpcProtocol.UNEXPECTED_CODE);
  }
}
