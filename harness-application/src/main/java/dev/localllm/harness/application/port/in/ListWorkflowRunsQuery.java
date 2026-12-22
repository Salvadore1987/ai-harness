package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListWorkflowRunsCriteria;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;

/**
 * Lists the runs of a directory, the newest first.
 */
public interface ListWorkflowRunsQuery {

  /**
   * Lists the runs of a directory, the newest first.
   *
   * @param criteria whose runs
   * @return the runs
   */
  List<WorkflowRunSummaryResult> execute(ListWorkflowRunsCriteria criteria);
}
