package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ValidateWorkflowCriteria;
import dev.localllm.harness.application.model.WorkflowProblem;

/**
 * Finds the mistakes that keep a workflow from running.
 */
public interface ValidateWorkflowQuery {

  /**
   * Finds the mistakes that keep a workflow from running.
   *
   * @param criteria the workflow
   * @return broken rules, empty if it can run
   */
  List<WorkflowProblem> execute(ValidateWorkflowCriteria criteria);
}
