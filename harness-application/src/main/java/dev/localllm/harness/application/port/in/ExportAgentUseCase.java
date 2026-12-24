package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.ExportAgentCommand;
import dev.localllm.harness.application.dto.result.ExportedAgentResult;

/**
 * Exports an agent to a file of its own, which can be imported again.
 */
public interface ExportAgentUseCase {

  /**
   * Exports an agent as its file is, or with {@code model: inherit}.
   *
   * @param command the agent and the file to write
   * @return the text and the written file
   * @throws dev.localllm.harness.application.exception.AgentNotFoundException if there is no such
   *     agent
   * @throws dev.localllm.harness.application.exception.ExportFileExistsException if the file
   *     exists and is not to be replaced
   */
  ExportedAgentResult execute(ExportAgentCommand command);
}
