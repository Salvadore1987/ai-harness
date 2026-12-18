package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ActiveSessionDeletionException;
import dev.localllm.harness.application.exception.AnswerNotFoundException;
import dev.localllm.harness.application.exception.NothingToExportException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.infrastructure.in.rpc.NoActiveSessionException;

/**
 * Missing session, no current session, deleting the current session, or no answer to save yet.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class RpcSessionErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof SessionNotFoundException
        || error instanceof ActiveSessionDeletionException
        || error instanceof NoActiveSessionException
        || error instanceof AnswerNotFoundException
        || error instanceof NothingToExportException;
  }

  @Override
  public String describe(Throwable error) {
    if (error instanceof ActiveSessionDeletionException) {
      return "Текущую сессию удалить нельзя: сначала начните новую или откройте другую";
    }
    if (error instanceof AnswerNotFoundException) {
      return "Сохранять нечего: в этой сессии ещё нет ответа модели";
    }
    if (error instanceof NothingToExportException) {
      return "Экспортировать нечего: в этой сессии ещё нет сообщений";
    }
    if (error instanceof NoActiveSessionException) {
      return "Сессия не начата: выберите проект или продолжите сохранённую сессию";
    }
    return "Сессия не найдена: " + error.getMessage();
  }
}
