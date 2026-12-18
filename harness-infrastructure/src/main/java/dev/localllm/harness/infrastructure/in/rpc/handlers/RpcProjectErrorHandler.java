package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.InitRequiresProjectException;

/**
 * {@code project.init} outside a project.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 7)
public class RpcProjectErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof InitRequiresProjectException;
  }

  @Override
  public String describe(Throwable error) {
    return "Правила проекта создаются только в проекте: в чате их нет";
  }
}
