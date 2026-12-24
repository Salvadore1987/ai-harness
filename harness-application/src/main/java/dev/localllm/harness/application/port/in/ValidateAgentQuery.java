package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ValidateAgentCriteria;
import dev.localllm.harness.application.model.AgentProblem;

/**
 * Finds the mistakes in an agent.
 */
public interface ValidateAgentQuery {

  /**
   * Finds the mistakes in an agent.
   *
   * @param criteria the agent
   * @return broken rules and warnings; the agent can be used if none is blocking
   */
  List<AgentProblem> execute(ValidateAgentCriteria criteria);
}
