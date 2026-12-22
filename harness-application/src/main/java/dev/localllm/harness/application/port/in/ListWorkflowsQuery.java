package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListWorkflowsCriteria;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;

/**
 * Lists the workflows a session sees.
 */
public interface ListWorkflowsQuery {

  /**
   * Lists the workflows a session sees.
   *
   * @param criteria directory of the session
   * @return workflows sorted by name, unreadable files included
   */
  List<WorkflowSummaryResult> execute(ListWorkflowsCriteria criteria);
}
