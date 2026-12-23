package dev.localllm.harness.application.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * A node of a workflow as its author wrote it. A draft may miss values its type needs or have
 * some the type does not use; the validator reports both.
 *
 * @param type what the node does
 * @param agent name of the agent that does the work, instead of a model and tools of its own
 * @param provider id of the provider of an agent
 * @param model model tag of an agent
 * @param thinking whether an agent reasons before it answers
 * @param tools names of the only tools an agent gets
 * @param prompt template of the prompt of an agent or of the text of a decision
 * @param outcomes ids of the next nodes by outcome, in the order of the file
 * @param maxVisits how many times a run may enter the node, {@code null} for the default
 * @param position place in the editor, {@code null} to lay the node out
 * @param onLimit id of the decision the run goes to instead of failing when this node has used
 *     up {@code maxVisits}, {@code null} to fail
 */
public record WorkflowNode(
    WorkflowNodeType type,
    @Nullable String agent,
    @Nullable String provider,
    @Nullable String model,
    boolean thinking,
    List<String> tools,
    @Nullable String prompt,
    Map<String, List<String>> outcomes,
    @Nullable Integer maxVisits,
    @Nullable WorkflowPosition position,
    @Nullable String onLimit) {

  /** Visits a node gets when {@code maxVisits} is absent. */
  public static final int DEFAULT_MAX_VISITS = 3;

  /**
   * Copies the collections and keeps the order of the outcomes.
   */
  public WorkflowNode {
    tools = List.copyOf(tools);
    Map<String, List<String>> copy = new LinkedHashMap<>();
    outcomes.forEach((outcome, targets) -> copy.put(outcome, List.copyOf(targets)));
    outcomes = Collections.unmodifiableMap(copy);
  }

  /**
   * A node that names no agent.
   *
   * @param type what the node does
   * @param provider id of the provider
   * @param model model tag
   * @param thinking whether the model reasons before it answers
   * @param tools names of the only tools it gets
   * @param prompt template of the prompt or of the text of a decision
   * @param outcomes ids of the next nodes by outcome
   * @param maxVisits how many times a run may enter the node, {@code null} for the default
   * @param position place in the editor, {@code null} to lay the node out
   * @param onLimit id of the decision for a used-up limit, {@code null} to fail
   */
  public WorkflowNode(WorkflowNodeType type, @Nullable String provider, @Nullable String model,
      boolean thinking, List<String> tools, @Nullable String prompt,
      Map<String, List<String>> outcomes, @Nullable Integer maxVisits,
      @Nullable WorkflowPosition position, @Nullable String onLimit) {
    this(type, null, provider, model, thinking, tools, prompt, outcomes, maxVisits, position,
        onLimit);
  }

  /**
   * Tells whether the node may change files or run commands. An agent gets every tool, so it may
   * unless it always works in plan mode.
   *
   * @param definition the agent the node names, {@code null} if there is none or it is unknown
   * @return whether it may
   */
  public boolean changesFiles(@Nullable AgentDefinition definition) {
    return agent == null ? !changingTools().isEmpty()
        : definition == null || definition.permissionMode() != PermissionMode.PLAN;
  }

  /**
   * Finds the tools of the node that may change files or run commands.
   *
   * @return those tools, in the order of the file
   */
  public List<String> changingTools() {
    return tools.stream().filter(tool -> !ReadingTools.NAMES.contains(tool)).toList();
  }
}
