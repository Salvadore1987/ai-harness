package dev.localllm.harness.application.fixture;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;

/**
 * Starts no agent and records the calls; every agent but {@code unknown} can run. The arguments
 * are read like in {@link FakeToolCallInspectorPort}.
 */
public final class FakeSubAgents implements RunSubAgentUseCase {

  private final List<RunSubAgentCommand> started = new ArrayList<>();

  @Override
  public boolean canRun(RunSubAgentCommand command) {
    return !command.call().argumentsJson().startsWith("unknown:");
  }

  @Override
  public ToolResult execute(RunSubAgentCommand command) {
    started.add(command);
    ToolCall call = command.call();
    return new ToolResult(call.id(), call.name(), "Answer of the agent", false, false,
        Duration.ZERO);
  }

  /**
   * Calls whose agent was started, oldest first.
   *
   * @return recorded commands
   */
  public List<RunSubAgentCommand> started() {
    return List.copyOf(started);
  }
}
