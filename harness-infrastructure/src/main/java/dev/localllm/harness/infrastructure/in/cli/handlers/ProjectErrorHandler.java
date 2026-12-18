package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.InitRequiresProjectException;

/**
 * {@code /init} outside a project.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 7)
public class ProjectErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof InitRequiresProjectException;
  }

  @Override
  public String describe(Throwable error) {
    return "/init работает в папке проекта: в чате правил проекта нет. Общие правила для всех "
        + "сессий — /init --global";
  }
}
