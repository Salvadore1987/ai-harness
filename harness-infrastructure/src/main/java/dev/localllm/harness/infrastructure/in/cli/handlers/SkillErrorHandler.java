package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.SkillNotFoundException;

/**
 * A skill the session does not see.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 9)
public class SkillErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof SkillNotFoundException;
  }

  @Override
  public String describe(Throwable error) {
    return "Такого skill нет. Список: /skills";
  }
}
