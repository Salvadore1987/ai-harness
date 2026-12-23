package dev.localllm.harness.infrastructure.out.console;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Prints the work of an agent the model called, every line after the name of the agent.
 *
 * @param lines prints the lines
 * @param agent name of the agent
 */
record ConsoleAgentOutput(LabelledLines lines, String agent) implements TurnOutputPort {

  @Override
  public void onThinking(String text) {
    lines.thinking(agent);
  }

  @Override
  public void onContent(String text) {
    lines.write(agent, text);
  }

  @Override
  public void onToolCall(ToolCall call) {
    lines.call(agent, call);
  }

  @Override
  public void onToolResult(ToolResult result) {
    lines.result(agent, result);
  }

  @Override
  public void onComplete(TurnResult result) {
    lines.endLine(agent);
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
