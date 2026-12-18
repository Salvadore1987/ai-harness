package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.NothingToExportException;

/**
 * Describes an export request in a session without stored messages.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 6)
public class ExportErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof NothingToExportException;
  }

  @Override
  public String describe(Throwable error) {
    return "Экспортировать нечего: в этой сессии ещё нет сообщений";
  }
}
