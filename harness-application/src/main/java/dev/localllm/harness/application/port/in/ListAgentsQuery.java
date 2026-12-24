package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListAgentsCriteria;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;

/**
 * Lists the agents a session sees.
 */
public interface ListAgentsQuery {

  /**
   * Lists the agents a session sees.
   *
   * @param criteria directory of the session
   * @return agents sorted by name, the project one before the global one it overrides,
   *     unreadable files included
   */
  List<AgentSummaryResult> execute(ListAgentsCriteria criteria);
}
