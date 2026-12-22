package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.port.in.ExecuteWorkflowRunUseCase;

/**
 * Runs the nodes of a prepared run.
 */
public class ExecuteWorkflowRunService implements ExecuteWorkflowRunUseCase {

  private final WorkflowRunner runner;
  private final WorkflowApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param runner moves the run from node to node
   * @param mapper builds the result
   */
  public ExecuteWorkflowRunService(
      WorkflowRunner runner,
      WorkflowApplicationMapper mapper) {
    this.runner = runner;
    this.mapper = mapper;
  }

  @Override
  public WorkflowRunSummaryResult execute(ExecuteWorkflowRunCommand command) {
    return mapper.toRunSummary(runner.run(command.runId()));
  }
}
