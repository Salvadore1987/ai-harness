package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;

/**
 * Runs an agent turn with every tool; the memory tools only while the memory of the session is
 * on. A provider that drives the agent loop itself gets the turn as a whole through
 * {@link AgentEngineTurn}, any other runs in {@link ToolLoop}.
 */
public class AgentLoopService implements RunAgentTurnUseCase {

  private final ToolLoop toolLoop;
  private final AgentEngineTurn engineTurn;
  private final TurnTools turnTools;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param toolLoop runs the turn of a provider the harness asks step by step
   * @param engineTurn runs the turn of a provider that drives the agent loop itself
   * @param turnTools selects the tools of the turn
   * @param mapper converts the command into the turn
   */
  public AgentLoopService(ToolLoop toolLoop, AgentEngineTurn engineTurn, TurnTools turnTools,
      TurnApplicationMapper mapper) {
    this.toolLoop = toolLoop;
    this.engineTurn = engineTurn;
    this.turnTools = turnTools;
    this.mapper = mapper;
  }

  @Override
  public TurnResult execute(RunAgentTurnCommand command) {
    ToolTurn turn = mapper.toToolTurn(command, PromptMode.AGENT);
    List<ToolSpec> tools = turnTools.select(PromptMode.AGENT, command.workingDirectory(),
        command.memoryEnabled(), command.knowledgeEnabled(), true,
        command.permissionMode() == PermissionMode.PLAN);
    if (engineTurn.drives(command.provider())) {
      return engineTurn.run(turn, tools);
    }
    return toolLoop.run(turn, tools);
  }
}
