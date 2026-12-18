package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;

/**
 * Runs an agent turn with every tool; the memory tools only while the memory of the session is
 * on.
 */
public class AgentLoopService implements RunAgentTurnUseCase {

  private final ToolLoop toolLoop;
  private final TurnTools turnTools;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param toolLoop runs the turn
   * @param turnTools selects the tools of the turn
   * @param mapper converts the command into the turn
   */
  public AgentLoopService(ToolLoop toolLoop, TurnTools turnTools, TurnApplicationMapper mapper) {
    this.toolLoop = toolLoop;
    this.turnTools = turnTools;
    this.mapper = mapper;
  }

  @Override
  public TurnResult execute(RunAgentTurnCommand command) {
    return toolLoop.run(mapper.toToolTurn(command, PromptMode.AGENT),
        turnTools.select(
            PromptMode.AGENT, command.workingDirectory(), command.memoryEnabled(), true));
  }
}
