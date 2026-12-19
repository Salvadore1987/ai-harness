package dev.localllm.harness.application.port.out;

import java.util.Optional;

import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.SessionId;

/**
 * Agent engine of a provider that runs the whole turn itself, such as Claude Code: the model, the
 * agent loop and the history of the model live in the engine, and it calls the harness tools
 * through a {@link ToolGateway}.
 *
 * <p>The core hands a turn to the engine instead of running {@code ToolLoop} when the provider
 * declares {@code drivesAgentLoop}.
 */
public interface AgentEnginePort {

  /**
   * Runs one turn, blocking until it ends.
   *
   * <p>The engine streams the reasoning and the answer through {@code onThinking} and
   * {@code onContent} of the output; the tool calls are shown by the gateway, and the core
   * finishes the turn with {@code onComplete} itself.
   *
   * @param request the turn
   * @param tools harness tools of the turn
   * @param output presentation of the streamed turn
   * @return answer, usage and status of the turn; its provider state is the engine state the next
   *     turn of the session gets back
   * @throws AgentEngineUnavailableException if the engine cannot start the turn
   * @throws AgentEngineFailedException if the turn ended with an error
   */
  ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools, TurnOutputPort output);

  /**
   * Cancels the running turn of a session, if any; the blocked {@link #runTurn} call then returns
   * with status {@code CANCELLED}.
   *
   * @param sessionId session whose turn is cancelled
   */
  void cancel(SessionId sessionId);

  /**
   * Releases what the engine keeps for a session, such as its process; a later turn of the
   * session starts the engine again from the stored engine state.
   *
   * @param sessionId session that is closed
   */
  void close(SessionId sessionId);

  /**
   * Compacts what the engine keeps of a session, such as the Claude Code history; the history of
   * the harness stays as it is.
   *
   * @param request the session: its directory, provider, model and stored engine state; the text
   *     is the command of the engine, such as {@code /compact}
   * @return outcome with the tokens before and after; not compacted if the engine keeps nothing
   *     for the session yet
   * @throws AgentEngineUnavailableException if the engine cannot be started
   * @throws AgentEngineFailedException if the engine fails to compact
   */
  default CompactionOutcome compact(AgentEngineRequest request) {
    return new CompactionOutcome(false, false, 0, 0);
  }

  /**
   * Tells how full the context of a session was after its last turn in this run.
   *
   * @param sessionId the session
   * @return what the engine reported; empty if no turn of the session ran since the start
   */
  default Optional<EngineUsage> usage(SessionId sessionId) {
    return Optional.empty();
  }
}
