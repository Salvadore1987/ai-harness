package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.SaveAgentCommand;
import dev.localllm.harness.application.dto.result.SavedAgentResult;

/**
 * Writes an agent file, also one with mistakes.
 */
public interface SaveAgentUseCase {

  /**
   * Writes an agent file, also one with mistakes.
   *
   * @param command the agent and where to write it
   * @return the new revision and the mistakes
   * @throws dev.localllm.harness.application.exception.AgentConflictException if the file
   *     changed since it was read
   */
  SavedAgentResult execute(SaveAgentCommand command);
}
