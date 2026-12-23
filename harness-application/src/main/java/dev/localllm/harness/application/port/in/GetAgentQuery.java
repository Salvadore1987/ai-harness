package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.GetAgentCriteria;
import dev.localllm.harness.application.dto.result.AgentResult;

/**
 * Reads an agent with its mistakes.
 */
public interface GetAgentQuery {

  /**
   * Reads an agent with its mistakes.
   *
   * @param criteria which agent
   * @return the agent
   * @throws dev.localllm.harness.application.exception.AgentNotFoundException if there is no
   *     such file
   */
  AgentResult execute(GetAgentCriteria criteria);
}
