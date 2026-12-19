package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.exception.ThinkingNotSupportedException;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * Describes failures caused by the selected model: missing, not loaded or lacking a
 * capability.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ModelErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof ModelNotFoundException
        || error instanceof ModelNotRunningException
        || error instanceof ThinkingNotSupportedException;
  }

  @Override
  public String describe(Throwable error) {
    if (error instanceof ModelNotFoundException notFound) {
      String model = notFound.getModel();
      ProviderKind kind = notFound.getKind();
      if (kind == null) {
        return "Модель " + model + " не найдена: провайдер " + notFound.getProvider()
            + " не настроен";
      }
      return switch (kind) {
        case OLLAMA -> "Модель " + model + " не найдена. Выполните: ollama pull " + model;
        case ANTHROPIC ->
            "Модель " + model + " не найдена в Claude API. Доступные модели: /list";
        case OPENAI_COMPATIBLE -> "Модель " + model + " не найдена у провайдера "
            + notFound.getProvider() + ". Доступные модели: /list";
        case CLAUDE_CODE ->
            "Модель " + model + " не найдена в Claude Code. Доступные модели: /list";
      };
    }
    if (error instanceof ModelNotRunningException notRunning) {
      return "Нет загруженной модели с именем или PID " + notRunning.getTarget()
          + ". Загруженные модели: /ps";
    }
    return "Режим размышлений недоступен: " + error.getMessage();
  }
}
