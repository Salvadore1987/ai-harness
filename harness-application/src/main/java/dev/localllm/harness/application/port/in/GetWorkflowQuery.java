package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.GetWorkflowCriteria;
import dev.localllm.harness.application.dto.result.WorkflowResult;

/**
 * Reads a workflow with its mistakes.
 */
public interface GetWorkflowQuery {

  /**
   * Reads a workflow with its mistakes.
   *
   * @param criteria which workflow
   * @return the workflow
   * @throws dev.localllm.harness.application.exception.WorkflowNotFoundException if there is no
   *     such file
   */
  WorkflowResult execute(GetWorkflowCriteria criteria);
}
