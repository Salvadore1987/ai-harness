package dev.localllm.harness.infrastructure.out.console;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Prints the work of an agent the model called, every line after the name of the agent.
 *
 * @param chat output of the chat and the lock of everything that is printed
 * @param lines prints the lines
 * @param agent label of the agent
 */
record ConsoleAgentOutput(ConsoleTurnOutputAdapter chat, LabelledLines lines, String agent)
    implements TurnOutputPort {

  @Override
  public void onThinking(String text) {
    synchronized (chat) {
      lines.thinking(agent);
    }
  }

  @Override
  public void onContent(String text) {
    synchronized (chat) {
      lines.write(agent, text);
    }
  }

  @Override
  public void onToolCall(ToolCall call) {
    synchronized (chat) {
      chat.nameAgent(call, agent);
      lines.call(agent, call);
    }
  }

  @Override
  public void onToolResult(ToolResult result) {
    synchronized (chat) {
      chat.endAgent(result.callId());
      lines.result(agent, result);
    }
  }

  @Override
  public Optional<TurnOutputPort> subAgent(SubAgentCall called) {
    return chat.subAgent(called);
  }

  @Override
  public void onAgentWaiting(@Nullable String writer) {
    if (writer != null) {
      synchronized (chat) {
        lines.waiting(agent, writer);
      }
    }
  }

  @Override
  public void onComplete(TurnResult result) {
    synchronized (chat) {
      lines.endLine(agent);
    }
  }

  @Override
  public void onCompaction(CompactionResult result) {
    // The history of an agent is not shown.
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    // Agents have no memory tools.
  }
}
