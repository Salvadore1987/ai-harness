package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;

/**
 * Runs the nodes of a prepared run until it ends, stops or waits for a decision.
 */
public interface ExecuteWorkflowRunUseCase {

  /**
   * Runs the nodes of a prepared run until it ends, stops or waits for a decision.
   *
   * @param command which run
   * @return how the run ended
   * @throws dev.localllm.harness.application.exception.WorkflowRunStateException
   *     if the run was not prepared in this process
   */
  WorkflowRunSummaryResult execute(ExecuteWorkflowRunCommand command);
}
