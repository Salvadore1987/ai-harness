package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.CreateAgentCommand;
import dev.localllm.harness.application.dto.query.NewAgentCriteria;
import dev.localllm.harness.application.model.AgentFile;

/**
 * Creates an agent the model described with {@code agent_create}. An existing file is never
 * replaced.
 */
public interface CreateAgentUseCase {

  /** Name of the tool that creates an agent. */
  String TOOL_NAME = "agent_create";

  /**
   * Checks a call and builds the file it is going to write, for the question to the user.
   *
   * @param criteria the call
   * @return the file, not written yet
   * @throws dev.localllm.harness.application.exception.HarnessException if the agent cannot
   *     be created; the message is for the model
   */
  AgentFile preview(NewAgentCriteria criteria);

  /**
   * Checks the agent again and writes its file.
   *
   * @param command the agent and where to write it
   * @return the written file
   * @throws dev.localllm.harness.application.exception.InvalidAgentDefinitionException if the
   *     agent has mistakes
   * @throws dev.localllm.harness.application.exception.AgentAlreadyExistsException if the
   *     name is taken
   */
  AgentFile execute(CreateAgentCommand command);
}
