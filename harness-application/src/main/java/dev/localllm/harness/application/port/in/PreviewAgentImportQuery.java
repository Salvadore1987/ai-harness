package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.query.PreviewAgentImportCriteria;
import dev.localllm.harness.application.dto.result.AgentImportResult;

/**
 * Reads an agent to import and finds its provider and model; writes nothing.
 */
public interface PreviewAgentImportQuery {

  /**
   * Reads the agent. The provider and the model come from {@code harness-model}, then from
   * {@code provider}; a Claude model without a provider belongs to Claude Code.
   *
   * @param criteria the file
   * @return the agent, its mistakes and the agents of the same name
   * @throws dev.localllm.harness.application.exception.UnreadableAgentFileException if it is not
   *     an agent file or has no name or description
   */
  AgentImportResult execute(PreviewAgentImportCriteria criteria);
}
