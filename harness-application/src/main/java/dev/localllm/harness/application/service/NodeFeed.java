package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeEvent.Kind;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Output of one visit: shows every fragment at once and stores the texts whole. Agent engines
 * call it from several threads.
 */
class NodeFeed implements TurnOutputPort, AutoCloseable {

  private final WorkflowRunId runId;
  private final String node;
  private final int visit;
  private final WorkflowRunPort runPort;
  private final WorkflowOutputPort outputPort;
  private final StringBuilder text = new StringBuilder();
  private Kind textKind = Kind.CONTENT;

  /**
   * Creates the output.
   *
   * @param runId the run
   * @param node id of the node
   * @param visit number of the visit
   * @param runPort stores the feed
   * @param outputPort shows the events
   */
  NodeFeed(WorkflowRunId runId, String node, int visit, WorkflowRunPort runPort,
      WorkflowOutputPort outputPort) {
    this.runId = runId;
    this.node = node;
    this.visit = visit;
    this.runPort = runPort;
    this.outputPort = outputPort;
  }

  @Override
  public void onThinking(String fragment) {
    write(Kind.THINKING, fragment);
  }

  @Override
  public void onContent(String fragment) {
    write(Kind.CONTENT, fragment);
  }

  @Override
  public synchronized void onToolCall(ToolCall call) {
    add(new NodeEvent(node, visit, Kind.TOOL_CALL, null, call, null, null));
  }

  @Override
  public synchronized void onToolResult(ToolResult result) {
    add(new NodeEvent(node, visit, Kind.TOOL_RESULT, null, null, result, null));
  }

  /** Ends a turn; a reminder of the outcome makes a second one. The runner takes the result. */
  @Override
  public synchronized void onComplete(TurnResult result) {
    flush();
  }

  @Override
  public void onCompaction(CompactionResult result) {
    // The history of a node is not shown.
  }

  @Override
  public void onMemoryChanged(MemoryChangeResult change) {
    // Nodes have no memory tools.
  }

  /** Stores the text an ended visit has left. */
  @Override
  public synchronized void close() {
    flush();
  }

  private synchronized void write(Kind kind, String fragment) {
    if (kind != textKind) {
      flush();
      textKind = kind;
    }
    text.append(fragment);
    outputPort.onNodeEvent(runId, new NodeEvent(node, visit, kind, fragment, null, null, null));
  }

  private void add(NodeEvent event) {
    flush();
    runPort.append(runId, event);
    outputPort.onNodeEvent(runId, event);
  }

  private void flush() {
    if (!text.isEmpty()) {
      String whole = text.toString();
      text.setLength(0);
      runPort.append(runId, new NodeEvent(node, visit, textKind, whole, null, null, null));
    }
  }
}
