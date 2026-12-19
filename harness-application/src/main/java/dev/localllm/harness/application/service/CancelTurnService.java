package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.port.in.CancelTurnUseCase;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ChatModelPort;

/**
 * Cancels the turn that is currently running: the active model stream stops at once, the agent
 * loop stops before its next step, and the agent engine of the session interrupts its turn.
 */
public class CancelTurnService implements CancelTurnUseCase {

  private final ChatModelPort chatModelPort;
  private final TurnCancellation cancellation;
  private final AgentEnginePort agentEnginePort;

  /**
   * Creates the service.
   *
   * @param chatModelPort language model whose active stream is cancelled
   * @param cancellation cancellation request checked by the agent loop
   * @param agentEnginePort agent engine whose turn of the session is interrupted
   */
  public CancelTurnService(ChatModelPort chatModelPort, TurnCancellation cancellation,
      AgentEnginePort agentEnginePort) {
    this.chatModelPort = chatModelPort;
    this.cancellation = cancellation;
    this.agentEnginePort = agentEnginePort;
  }

  @Override
  public void execute(CancelTurnCommand command) {
    cancellation.request();
    chatModelPort.cancelActive();
    agentEnginePort.cancel(command.sessionId());
  }
}
