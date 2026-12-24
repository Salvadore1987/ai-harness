package dev.localllm.harness.application.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeEvent.Kind;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Output of one visit, or of an agent called during it: shows every fragment at once and
 * stores the texts whole. Agent engines
 * call it from several threads.
 */
class NodeFeed implements TurnOutputPort, AutoCloseable {

  private final WorkflowRunId runId;
  private final String node;
  private final int visit;
  private final WorkflowRunPort runPort;
  private final WorkflowOutputPort outputPort;
  private final StringBuilder text = new StringBuilder();
  /** The agent whose work this is, {@code null} for that of the node. */
  private final @Nullable SubAgentCall subAgent;
  /** Feeds of the called agents at work, by the id of the call. */
  private final Map<String, NodeFeed> agents = new HashMap<>();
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
    this(runId, node, visit, runPort, outputPort, null);
  }

  private NodeFeed(WorkflowRunId runId, String node, int visit, WorkflowRunPort runPort,
      WorkflowOutputPort outputPort, @Nullable SubAgentCall subAgent) {
    this.runId = runId;
    this.node = node;
    this.visit = visit;
    this.runPort = runPort;
    this.outputPort = outputPort;
    this.subAgent = subAgent;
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
    add(event(Kind.TOOL_CALL, null, call, null));
  }

  @Override
  public synchronized void onToolResult(ToolResult result) {
    NodeFeed agent = agents.remove(result.callId());
    if (agent != null) {
      agent.close();
    }
    add(event(Kind.TOOL_RESULT, null, null, result));
  }

  /** The agents of one answer write at the same time, so each of them gets its own feed. */
  @Override
  public synchronized Optional<TurnOutputPort> subAgent(SubAgentCall agent) {
    NodeFeed feed = new NodeFeed(runId, node, visit, runPort, outputPort, agent);
    agents.put(agent.id(), feed);
    return Optional.of(feed);
  }

  @Override
  public void onAgentWaiting(@Nullable String writer) {
    outputPort.onNodeEvent(runId, event(Kind.AGENT_WAITING, writer, null, null));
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
    agents.values().forEach(NodeFeed::close);
    flush();
  }

  private synchronized void write(Kind kind, String fragment) {
    if (kind != textKind) {
      flush();
      textKind = kind;
    }
    text.append(fragment);
    outputPort.onNodeEvent(runId, event(kind, fragment, null, null));
  }

  private NodeEvent event(Kind kind, @Nullable String fragment, @Nullable ToolCall call,
      @Nullable ToolResult result) {
    return new NodeEvent(node, visit, kind, fragment, call, result, null, subAgent);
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
      runPort.append(runId, event(textKind, whole, null, null));
    }
  }
}
