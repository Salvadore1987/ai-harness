package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.InvalidWorkflowNameException;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.exception.WorkflowRequiresProjectException;
import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.exception.WorkflowRunNotFoundException;
import dev.localllm.harness.application.exception.WorkflowRunStateException;

/**
 * Unknown workflows and runs, a run another process works on, or one in the wrong state.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 15)
public class WorkflowErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof WorkflowNotFoundException
        || error instanceof InvalidWorkflowNameException
        || error instanceof WorkflowRequiresProjectException
        || error instanceof WorkflowNotRunnableException
        || error instanceof WorkflowRunNotFoundException
        || error instanceof WorkflowRunBusyException
        || error instanceof WorkflowRunStateException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case WorkflowNotFoundException ignored ->
          "Нет workflow с таким именем: список — harness workflow list";
      case InvalidWorkflowNameException ignored ->
          "Имя workflow — до 64 строчных латинских букв, цифр и дефисов";
      case WorkflowRequiresProjectException ignored ->
          "Папка не проект: здесь видны только общие workflow";
      case WorkflowRunNotFoundException ignored ->
          "Нет запуска с таким id: список — harness workflow runs";
      case WorkflowRunBusyException ignored ->
          "Запуск уже выполняется: в этом процессе, другом терминале или в desktop";
      case WorkflowNotRunnableException ignored -> "Workflow нельзя запустить: "
          + error.getMessage();
      default -> "Действие недоступно в текущем состоянии запуска: " + error.getMessage();
    };
  }
}
