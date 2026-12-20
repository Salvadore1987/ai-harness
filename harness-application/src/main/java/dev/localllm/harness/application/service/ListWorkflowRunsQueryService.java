package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListWorkflowRunsCriteria;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.port.in.ListWorkflowRunsQuery;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Lists the runs of a directory.
 */
public class ListWorkflowRunsQueryService implements ListWorkflowRunsQuery {

  private final WorkflowRunPort runPort;
  private final WorkflowApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param runPort stored runs
   * @param mapper builds the result
   */
  public ListWorkflowRunsQueryService(
      WorkflowRunPort runPort,
      WorkflowApplicationMapper mapper) {
    this.runPort = runPort;
    this.mapper = mapper;
  }

  @Override
  public List<WorkflowRunSummaryResult> execute(ListWorkflowRunsCriteria criteria) {
    return runPort.list().stream()
        .filter(run -> run.workingDirectory().equals(criteria.workingDirectory()))
        .map(mapper::toRunSummary)
        .toList();
  }
}
