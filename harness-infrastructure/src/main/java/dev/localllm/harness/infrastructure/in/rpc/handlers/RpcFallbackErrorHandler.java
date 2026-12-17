package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.HarnessException;

/**
 * Any other failure: a harness exception keeps its own message, anything else is unexpected.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class RpcFallbackErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return true;
  }

  @Override
  public String describe(Throwable error) {
    if (error instanceof HarnessException) {
      return String.valueOf(error.getMessage());
    }
    return "Непредвиденная ошибка: " + error.getMessage()
        + ". Подробности в ~/.harness/logs/harness.log";
  }
}
