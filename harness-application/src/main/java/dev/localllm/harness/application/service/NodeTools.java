package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;

/**
 * Tools of one visit of an agent node: the ones the node lists, or for an agent all but those of
 * the chat, and, when it has several
 * outcomes, {@code workflow_outcome}, whose calls end here and choose the outcome.
 */
class NodeTools implements ToolExecutorPort {

  /** Tool with which the agent chooses the outcome of its node. */
  static final String OUTCOME_TOOL = "workflow_outcome";

  private final ToolExecutorPort registry;
  private final ToolCallInspectorPort inspectorPort;
  private final List<String> outcomes;
  private final List<ToolSpec> tools;
  private volatile @Nullable String outcome;

  /**
   * Selects the tools.
   *
   * @param node the agent node
   * @param names names of the tools the node lists, {@code null} for an agent
   * @param registry all registered tools
   * @param inspectorPort reads the chosen outcome
   * @throws WorkflowNodeFailedException if a tool of the node is not registered
   */
  NodeTools(WorkflowNode node, @Nullable List<String> names, ToolExecutorPort registry,
      ToolCallInspectorPort inspectorPort) {
    this.registry = registry;
    this.inspectorPort = inspectorPort;
    this.outcomes = List.copyOf(node.outcomes().keySet());
    this.tools = names == null ? forAgent(registry.available())
        : select(names, registry.available());
    if (outcomes.size() > 1) {
      tools.add(outcomeTool());
    } else {
      outcome = outcomes.getFirst();
    }
  }

  /**
   * Selects the tools of an agent: all but those of the chat.
   *
   * @param registered all registered tools
   * @return the tools in a new list
   */
  static List<ToolSpec> forAgent(List<ToolSpec> registered) {
    return new ArrayList<>(registered.stream()
        .filter(tool -> !WorkflowValidator.CHAT_TOOLS.contains(tool.name())).toList());
  }

  private static List<ToolSpec> select(List<String> names, List<ToolSpec> registered) {
    List<ToolSpec> selected = new ArrayList<>(
        registered.stream().filter(tool -> names.contains(tool.name())).toList());
    List<String> found = selected.stream().map(ToolSpec::name).toList();
    names.stream().filter(name -> !found.contains(name)).findFirst().ifPresent(name -> {
      throw new WorkflowNodeFailedException(WorkflowNodeFailedException.Reason.UNKNOWN_TOOL,
          "The tool " + name + " of the node is not available");
    });
    return selected;
  }

  /** The names of the outcomes are ids, so they need no escaping. */
  private ToolSpec outcomeTool() {
    String names = outcomes.stream().map(name -> '"' + name + '"')
        .collect(Collectors.joining(","));
    return new ToolSpec(OUTCOME_TOOL, "Chooses the outcome of your work, which decides what "
        + "happens next. The last call counts.",
        "{\"type\":\"object\",\"properties\":{\"outcome\":{\"type\":\"string\",\"enum\":["
            + names + "]}},\"required\":[\"outcome\"],\"additionalProperties\":false}",
        ToolSource.BUILTIN, null);
  }

  /**
   * Tells the outcome of the node.
   *
   * @return the only or the last chosen outcome, {@code null} if none was chosen yet
   */
  @Nullable String outcome() {
    return outcome;
  }

  /**
   * Tells the agent about its outcomes.
   *
   * @return the names for a prompt; empty when there is nothing to choose
   */
  String choices() {
    return outcomes.size() > 1 ? String.join(", ", outcomes) : "";
  }

  @Override
  public List<ToolSpec> available() {
    return List.copyOf(tools);
  }

  @Override
  public ToolResult execute(ToolCall call, SessionId sessionId, Path workingDirectory,
      @Nullable AgentMemory memory) {
    if (!OUTCOME_TOOL.equals(call.name())) {
      return registry.execute(call, sessionId, workingDirectory, memory);
    }
    String chosen = inspectorPort.outcome(call).orElse("");
    if (!outcomes.contains(chosen)) {
      return ToolResult.rejected(call, "Unknown outcome. Choose one of: " + choices());
    }
    outcome = chosen;
    return new ToolResult(call.id(), call.name(), "Outcome " + chosen + " is recorded. Now write "
        + "your complete result as the answer: the next step sees only that message.",
        false, false, Duration.ZERO);
  }
}
