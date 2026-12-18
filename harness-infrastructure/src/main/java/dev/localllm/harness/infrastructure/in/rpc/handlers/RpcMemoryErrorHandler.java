package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AmbiguousMemoryReferenceException;
import dev.localllm.harness.application.exception.InvalidMemoryTextException;
import dev.localllm.harness.application.exception.MemoryEntryNotFoundException;
import dev.localllm.harness.application.exception.MemoryRequiresProjectException;
import dev.localllm.harness.application.service.MemoryCatalog;

/**
 * Unknown or ambiguous memory entry, a project entry outside a project, or a wrong text.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 8)
public class RpcMemoryErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof MemoryEntryNotFoundException
        || error instanceof AmbiguousMemoryReferenceException
        || error instanceof MemoryRequiresProjectException
        || error instanceof InvalidMemoryTextException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case MemoryEntryNotFoundException ignored -> "Такой записи в памяти нет";
      case AmbiguousMemoryReferenceException ignored ->
          "Под этот id подходит несколько записей: укажите полный id";
      case MemoryRequiresProjectException ignored ->
          "В чате нет проекта: сохраните запись в общую память";
      default -> "Текст записи пустой или длиннее " + MemoryCatalog.MAX_TEXT_LENGTH
          + " символов";
    };
  }
}
