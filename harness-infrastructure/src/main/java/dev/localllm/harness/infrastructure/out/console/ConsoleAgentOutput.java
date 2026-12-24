package dev.localllm.harness.infrastructure.out.console;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Prints the work of an agent the model called, every line after the name of the agent.
 *
 * @param terminal lock of everything else that is printed
 * @param lines prints the lines
 * @param agent name of the agent, with a number if it was called more than once
 */
record ConsoleAgentOutput(Object terminal, LabelledLines lines, String agent)
    implements TurnOutputPort {

  @Override
  public void onThinking(String text) {
    synchronized (terminal) {
      lines.thinking(agent);
    }
  }

  @Override
  public void onContent(String text) {
    synchronized (terminal) {
      lines.write(agent, text);
    }
  }

  @Override
  public void onToolCall(ToolCall call) {
    synchronized (terminal) {
      lines.call(agent, call);
    }
  }

  @Override
  public void onToolResult(ToolResult result) {
    synchronized (terminal) {
      lines.result(agent, result);
    }
  }

  @Override
  public void onAgentWaiting(@Nullable String writer) {
    if (writer != null) {
      synchronized (terminal) {
        lines.waiting(agent, writer);
      }
    }
  }

  @Override
  public void onComplete(TurnResult result) {
    synchronized (terminal) {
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
