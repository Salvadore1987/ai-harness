package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ValidateAgentCriteria;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.port.in.ValidateAgentQuery;

/**
 * Finds the mistakes in an agent.
 */
public class ValidateAgentQueryService implements ValidateAgentQuery {

  private final AgentValidator validator;

  /**
   * Creates the service.
   *
   * @param validator finds the mistakes
   */
  public ValidateAgentQueryService(AgentValidator validator) {
    this.validator = validator;
  }

  @Override
  public List<AgentProblem> execute(ValidateAgentCriteria criteria) {
    return validator.validate(criteria.definition(), criteria.workingDirectory());
  }
}
