package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Shows nothing: for the work of an agent in a client that shows only its call and its answer.
 */
final class SilentTurnOutput implements TurnOutputPort {

  static final SilentTurnOutput INSTANCE = new SilentTurnOutput();

  private SilentTurnOutput() {
  }

  @Override
  public void onThinking(String text) {
    // Not shown.
  }

  @Override
  public void onContent(String text) {
    // Not shown.
  }

  @Override
  public void onToolCall(ToolCall call) {
    // Not shown.
  }

  @Override
  public void onToolResult(ToolResult result) {
    // Not shown.
  }

  @Override
  public void onComplete(TurnResult result) {
    // Not shown.
  }

  @Override
  public void onCompaction(CompactionResult result) {
    // Not shown.
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    // Not shown.
  }
}
