package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentLimitExceededException;
import dev.localllm.harness.application.exception.TurnInProgressException;

/**
 * The agent loop stopped at one of its limits, or a turn is already running.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class RpcAgentErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof AgentLimitExceededException
        || error instanceof TurnInProgressException;
  }

  @Override
  public String describe(Throwable error) {
    if (!(error instanceof AgentLimitExceededException limit)) {
      return "Ход уже выполняется: дождитесь ответа или остановите его";
    }
    return switch (limit.getLimit()) {
      case ITERATIONS -> "Агент остановлен: " + limit.getValue()
          + " запросов к модели без финального ответа (harness.agent.max-iterations). "
          + "Результаты инструментов сохранены — напишите «продолжай», чтобы продолжить";
      case PARSE_FAILURES -> "Агент остановлен: модель " + limit.getValue()
          + " раза подряд вызвала несуществующие инструменты (harness.agent.max-parse-failures)";
    };
  }
}
