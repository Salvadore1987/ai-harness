package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.CompactSessionCommand;
import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.port.in.CompactSessionUseCase;

/**
 * Compacts the history of a session on user request. A provider that drives the agent loop
 * compacts the history its engine keeps; the others get a summary of the older messages.
 */
public class CompactSessionService implements CompactSessionUseCase {

  private final ConversationCompactor compactor;
  private final AgentEngineTurn engineTurn;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param compactor performs the compaction
   * @param engineTurn compacts the history of a provider that drives the agent loop
   * @param mapper converts the outcome into the result
   */
  public CompactSessionService(ConversationCompactor compactor, AgentEngineTurn engineTurn,
      TurnApplicationMapper mapper) {
    this.compactor = compactor;
    this.engineTurn = engineTurn;
    this.mapper = mapper;
  }

  @Override
  public CompactionResult execute(CompactSessionCommand command) {
    if (engineTurn.drives(command.provider())) {
      return mapper.toCompactionResult(engineTurn.compact(command.sessionId(),
          command.workingDirectory(), command.provider(), command.model()));
    }
    return mapper.toCompactionResult(
        compactor.compact(command.sessionId(), command.provider(), command.model()));
  }
}
