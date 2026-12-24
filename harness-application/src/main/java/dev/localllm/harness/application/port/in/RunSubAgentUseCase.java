package dev.localllm.harness.application.port.in;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.model.ToolResult;

/**
 * Runs an agent the model called with {@code agent_run}.
 */
public interface RunSubAgentUseCase {

  /** Name of the tool. */
  String TOOL_NAME = "agent_run";

  /**
   * Tells whether the session has the called agent and can use it. There is no reason to ask the
   * user about another one: {@link #execute} answers such a call with an error.
   *
   * @param command the call and the turn it belongs to
   * @return whether the agent can start
   */
  boolean canRun(RunSubAgentCommand command);

  /**
   * Runs the agent in a session of its own until it has answered.
   *
   * @param command the call and the turn it belongs to
   * @return the answer of the agent, or a failed result that tells the model what went wrong
   */
  ToolResult execute(RunSubAgentCommand command);
}
