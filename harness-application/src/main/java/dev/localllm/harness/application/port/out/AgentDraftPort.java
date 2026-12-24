package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.Optional;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Reads the agent from the arguments of an {@code agent_create} call.
 */
public interface AgentDraftPort {

  /**
   * Reads the agent the way the tool itself does.
   *
   * @param call the call
   * @param workingDirectory directory of the session
   * @return the command of the call; empty if the arguments cannot be read
   */
  Optional<CreateAgentCommand> read(ToolCall call, Path workingDirectory);
}
