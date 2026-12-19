package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.exception.ThinkingNotSupportedException;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * Unknown model, model not loaded, or thinking the model cannot do.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RpcModelErrorHandler implements RpcExceptionHandler {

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
        case ANTHROPIC -> "Модель " + model + " не найдена в Claude API";
        case OPENAI_COMPATIBLE ->
            "Модель " + model + " не найдена у провайдера " + notFound.getProvider();
        case CLAUDE_CODE -> "Модель " + model + " не найдена в Claude Code";
      };
    }
    if (error instanceof ModelNotRunningException notRunning) {
      return "Нет загруженной модели с именем или PID " + notRunning.getTarget();
    }
    return "Режим размышлений недоступен: " + error.getMessage();
  }
}
