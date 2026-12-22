package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.result.WorkflowRunResult;

/**
 * Reads a run with its feed.
 */
public interface GetWorkflowRunQuery {

  /**
   * Reads a run with its feed.
   *
   * @param criteria which run
   * @return the run
   * @throws dev.localllm.harness.application.exception.WorkflowRunNotFoundException
   *     if there is none
   */
  WorkflowRunResult execute(GetWorkflowRunCriteria criteria);
}
