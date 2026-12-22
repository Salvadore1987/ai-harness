package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.SaveWorkflowCommand;
import dev.localllm.harness.application.dto.result.SavedWorkflowResult;

/**
 * Writes a workflow file, also one with mistakes.
 */
public interface SaveWorkflowUseCase {

  /**
   * Writes a workflow file, also one with mistakes.
   *
   * @param command the workflow and where to write it
   * @return the new revision and the mistakes
   * @throws dev.localllm.harness.application.exception.WorkflowConflictException if the file
   *     changed since it was read
   */
  SavedWorkflowResult execute(SaveWorkflowCommand command);
}
