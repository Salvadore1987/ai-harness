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
 * @param provider id of the provider of an agent
 * @param model model tag of an agent
 * @param thinking whether an agent reasons before it answers
 * @param tools names of the only tools an agent gets
 * @param prompt template of the prompt of an agent or of the text of a decision
 * @param outcomes ids of the next nodes by outcome, in the order of the file
 * @param maxVisits how many times a run may enter the node, {@code null} for the default
 * @param position place in the editor, {@code null} to lay the node out
 */
public record WorkflowNode(
    WorkflowNodeType type,
    @Nullable String provider,
    @Nullable String model,
    boolean thinking,
    List<String> tools,
    @Nullable String prompt,
    Map<String, List<String>> outcomes,
    @Nullable Integer maxVisits,
    @Nullable WorkflowPosition position) {

  /**
   * Copies the collections and keeps the order of the outcomes.
   */
  public WorkflowNode {
    tools = List.copyOf(tools);
    Map<String, List<String>> copy = new LinkedHashMap<>();
    outcomes.forEach((outcome, targets) -> copy.put(outcome, List.copyOf(targets)));
    outcomes = Collections.unmodifiableMap(copy);
  }
}
