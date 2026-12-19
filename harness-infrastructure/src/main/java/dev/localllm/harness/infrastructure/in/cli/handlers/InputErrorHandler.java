package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.cli.InputCancelledException;

/**
 * Describes a question of a command left without an answer.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 12)
public class InputErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof InputCancelledException;
  }

  @Override
  public String describe(Throwable error) {
    return "Ввод прерван, ничего не изменено";
  }
}
