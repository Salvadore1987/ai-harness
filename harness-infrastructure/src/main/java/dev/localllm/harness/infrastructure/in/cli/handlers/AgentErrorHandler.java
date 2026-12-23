package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.exception.AgentNotFoundException;
import dev.localllm.harness.application.exception.AgentRequiresProjectException;
import dev.localllm.harness.application.exception.InvalidAgentNameException;
import dev.localllm.harness.infrastructure.in.cli.UnreadablePromptFileException;

/**
 * Unknown agents, names that are taken or invalid, and an unreadable role file.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 16)
public class AgentErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof AgentNotFoundException
        || error instanceof InvalidAgentNameException
        || error instanceof AgentRequiresProjectException
        || error instanceof AgentConflictException
        || error instanceof UnreadablePromptFileException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case AgentNotFoundException ignored ->
          "Нет агента с таким именем: список — harness agents list";
      case InvalidAgentNameException ignored ->
          "Имя агента — до 64 строчных латинских букв, цифр и дефисов";
      case AgentRequiresProjectException ignored ->
          "Папка не проект: добавьте --scope global";
      case AgentConflictException ignored ->
          "Агент с таким именем уже есть или его файл только что изменился: "
              + "harness agents list";
      default -> "Файл с ролью не прочитан, нужен текст в UTF-8: " + error.getMessage();
    };
  }
}
