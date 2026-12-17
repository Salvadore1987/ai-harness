package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;

/**
 * Requests that break the protocol: the message is already user-facing.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RpcProtocolErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof RpcProtocolException;
  }

  @Override
  public String describe(Throwable error) {
    return String.valueOf(error.getMessage());
  }
}
