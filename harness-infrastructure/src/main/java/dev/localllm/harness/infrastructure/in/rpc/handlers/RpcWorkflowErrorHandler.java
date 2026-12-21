package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.InvalidWorkflowNameException;
import dev.localllm.harness.application.exception.WorkflowConflictException;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.exception.WorkflowRequiresProjectException;
import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.exception.WorkflowRunNotFoundException;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.infrastructure.in.rpc.WorkflowRunInProgressException;
import dev.localllm.harness.infrastructure.in.shared.WorkflowProblemTexts;

/**
 * Unknown workflows and runs, a file changed by someone else, a workflow that cannot run, a run
 * that executes or is in the wrong state.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 15)
public class RpcWorkflowErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof WorkflowNotFoundException
        || error instanceof InvalidWorkflowNameException
        || error instanceof WorkflowRequiresProjectException
        || error instanceof WorkflowConflictException
        || error instanceof WorkflowNotRunnableException
        || error instanceof WorkflowRunNotFoundException
        || error instanceof WorkflowRunBusyException
        || error instanceof WorkflowRunInProgressException
        || error instanceof WorkflowRunStateException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case WorkflowNotFoundException ignored -> "Нет workflow с таким именем";
      case InvalidWorkflowNameException ignored ->
          "Имя workflow — до 64 строчных латинских букв, цифр и дефисов";
      case WorkflowRequiresProjectException ignored ->
          "Папка не проект: здесь доступны только общие workflow";
      case WorkflowConflictException ignored ->
          "Файл workflow изменён снаружи: откройте его заново, чтобы не затереть правки";
      case WorkflowNotRunnableException notRunnable -> notRunnable.getProblems().isEmpty()
          ? "Workflow нельзя запустить: " + notRunnable.getMessage()
          : "Workflow нельзя запустить: " + String.join("; ",
              notRunnable.getProblems().stream().map(WorkflowProblemTexts::describe).toList());
      case WorkflowRunNotFoundException ignored -> "Запуск не найден";
      case WorkflowRunBusyException ignored ->
          "Запуск уже выполняется: в этом окне, в другом окне или в терминале";
      case WorkflowRunInProgressException ignored ->
          "Выполняется workflow: дождитесь, пока он остановится или спросит решение";
      default -> "Действие недоступно в текущем состоянии запуска: " + error.getMessage();
    };
  }
}
