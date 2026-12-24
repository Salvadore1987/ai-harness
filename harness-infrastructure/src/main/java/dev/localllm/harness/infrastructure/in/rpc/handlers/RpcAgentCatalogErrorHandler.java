package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.exception.AgentRequiresProjectException;
import dev.localllm.harness.application.exception.InvalidAgentNameException;
import dev.localllm.harness.application.exception.UnreadableAgentFileException;

/**
 * Unknown agents, invalid names, files changed by someone else and files that are no agents.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 16)
public class RpcAgentCatalogErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof AgentNotFoundException
        || error instanceof InvalidAgentNameException
        || error instanceof AgentRequiresProjectException
        || error instanceof AgentConflictException
        || error instanceof UnreadableAgentFileException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case AgentNotFoundException ignored -> "Нет агента с таким именем";
      case InvalidAgentNameException ignored ->
          "Имя агента — до 64 строчных латинских букв, цифр и дефисов";
      case AgentRequiresProjectException ignored ->
          "Папка не проект: здесь доступны только общие агенты";
      case AgentConflictException ignored ->
          "Файл агента изменён снаружи или имя уже занято: откройте агента заново, "
              + "чтобы не затереть правки";
      default -> "Это не файл агента: " + error.getMessage();
    };
  }
}
