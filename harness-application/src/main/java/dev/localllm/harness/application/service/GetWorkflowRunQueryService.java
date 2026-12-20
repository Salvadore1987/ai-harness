package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.result.WorkflowRunResult;
import dev.localllm.harness.application.exception.WorkflowRunNotFoundException;
import dev.localllm.harness.application.port.in.GetWorkflowRunQuery;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Reads a run with its feed.
 */
public class GetWorkflowRunQueryService implements GetWorkflowRunQuery {

  private final WorkflowRunPort runPort;

  /**
   * Creates the service.
   *
   * @param runPort stored runs
   */
  public GetWorkflowRunQueryService(
      WorkflowRunPort runPort) {
    this.runPort = runPort;
  }

  @Override
  public WorkflowRunResult execute(GetWorkflowRunCriteria criteria) {
    return runPort.find(criteria.runId())
        .map(run -> new WorkflowRunResult(run, runPort.events(run.id())))
        .orElseThrow(() -> new WorkflowRunNotFoundException(criteria.runId()));
  }
}
