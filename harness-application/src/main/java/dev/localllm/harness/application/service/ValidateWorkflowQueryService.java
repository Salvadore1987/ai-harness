package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ValidateWorkflowCriteria;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.port.in.ValidateWorkflowQuery;

/**
 * Finds the mistakes that keep a workflow from running.
 */
public class ValidateWorkflowQueryService implements ValidateWorkflowQuery {

  private final WorkflowValidator validator;

  /**
   * Creates the service.
   *
   * @param validator finds the mistakes
   */
  public ValidateWorkflowQueryService(WorkflowValidator validator) {
    this.validator = validator;
  }

  @Override
  public List<WorkflowProblem> execute(ValidateWorkflowCriteria criteria) {
    return validator.validate(criteria.definition(), criteria.workingDirectory());
  }
}
