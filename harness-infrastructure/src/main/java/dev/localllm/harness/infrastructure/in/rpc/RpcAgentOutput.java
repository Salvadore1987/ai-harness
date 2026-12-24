package dev.localllm.harness.infrastructure.in.rpc;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;

/**
 * Presents the work of an agent the model called as the {@code turn.*} notifications of the turn,
 * marked with the call and the name of the agent.
 *
 * @param notifier sends the notifications
 * @param mapper builds their params
 * @param turnId id of the turn
 * @param agent the call
 */
record RpcAgentOutput(RpcNotifier notifier, RpcNotificationMapper mapper, String turnId,
    SubAgentCall agent) implements TurnOutputPort {

  @Override
  public void onThinking(String text) {
    notifier.notify("turn.thinking", mapper.toTurnText(turnId, text, agent));
  }

  @Override
  public void onContent(String text) {
    notifier.notify("turn.content", mapper.toTurnText(turnId, text, agent));
  }

  @Override
  public void onToolCall(ToolCall call) {
    notifier.notify("turn.toolCall", mapper.toTurnToolCall(turnId, call, agent));
  }

  @Override
  public void onToolResult(ToolResult result) {
    notifier.notify("turn.toolResult", mapper.toTurnToolResult(turnId, result, agent));
  }

  @Override
  public Optional<TurnOutputPort> subAgent(SubAgentCall called) {
    return Optional.of(new RpcAgentOutput(notifier, mapper, turnId, called));
  }

  @Override
  public void onAgentWaiting(@Nullable String writer) {
    notifier.notify("turn.agentWaiting", mapper.toAgentWaiting(turnId, agent, writer));
  }

  @Override
  public void onComplete(TurnResult result) {
    // The end of an agent is the result of its call.
  }

  @Override
  public void onCompaction(CompactionResult result) {
    // The history of an agent is not shown.
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    // The memory tools report to the output of the chat.
  }
}
