package dev.localllm.harness.infrastructure.out.routing;

import java.util.Optional;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;

/**
 * The {@link TurnOutputPort} the services get: passes every event to the presentation the
 * process runs with. The terminal by default; {@code harness serve} routes the turns to the
 * desktop client before it reads the first request.
 */
@Primary
@Component
public class RoutingTurnOutputAdapter implements TurnOutputPort {

  private volatile TurnOutputPort target;

  /**
   * Creates the router.
   *
   * @param console presentation used until another one is routed
   */
  public RoutingTurnOutputAdapter(ConsoleTurnOutputAdapter console) {
    this.target = console;
  }

  /**
   * Sends the following turns to another presentation.
   *
   * @param presentation the new target
   */
  public void route(TurnOutputPort presentation) {
    this.target = presentation;
  }

  @Override
  public void onThinking(String text) {
    target.onThinking(text);
  }

  @Override
  public void onContent(String text) {
    target.onContent(text);
  }

  @Override
  public void onToolCall(ToolCall call) {
    target.onToolCall(call);
  }

  @Override
  public void onToolResult(ToolResult result) {
    target.onToolResult(result);
  }

  @Override
  public void onComplete(TurnResult result) {
    target.onComplete(result);
  }

  @Override
  public void onCompaction(CompactionResult result) {
    target.onCompaction(result);
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    target.onMemoryChanged(change);
  }

  @Override
  public Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    return target.subAgent(agent);
  }

  @Override
  public void onKnowledgeProgress(KnowledgeProgressResult progress) {
    target.onKnowledgeProgress(progress);
  }

  @Override
  public void onWarning(String message) {
    target.onWarning(message);
  }

  @Override
  public boolean opensChats() {
    return target.opensChats();
  }
}
