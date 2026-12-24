package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.Optional;

import dev.localllm.harness.application.model.AgentTask;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.ToolCall;

/**
 * Reads from the arguments of a built-in tool call what the call is going to touch.
 */
public interface ToolCallInspectorPort {

  /**
   * Finds the command line of a {@code run_command} call.
   *
   * @param call the call
   * @return the command; empty if the arguments cannot be read
   */
  Optional<String> command(ToolCall call);

  /**
   * Finds the plan of a {@code present_plan} call.
   *
   * @param call the call
   * @return the plan; empty if the arguments cannot be read
   */
  Optional<String> plan(ToolCall call);

  /**
   * Finds the outcome a workflow node chose with a {@code workflow_outcome} call.
   *
   * @param call the call
   * @return the outcome; empty if the arguments cannot be read
   */
  Optional<String> outcome(ToolCall call);

  /**
   * Finds what an {@code agent_run} call asks for.
   *
   * @param call the call
   * @return the agent and its task; empty if one of them is missing or cannot be read
   */
  Optional<AgentTask> agentTask(ToolCall call);

  /**
   * Finds where the file that a call changes really is, symbolic links included.
   *
   * @param call call of a tool with a {@code path} argument
   * @param workingDirectory directory of the project
   * @return location of the file; {@link FileLocation#OUTSIDE} if it cannot be determined
   */
  FileLocation location(ToolCall call, Path workingDirectory);
}
