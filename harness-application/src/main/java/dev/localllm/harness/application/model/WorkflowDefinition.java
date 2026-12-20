package dev.localllm.harness.application.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * A graph of agents, decisions and joins. It may be a draft with mistakes: it can be stored, and
 * only a run needs a valid one.
 *
 * @param name name of the workflow, also of its file
 * @param description what it is for
 * @param start id of the first node
 * @param nodes nodes by id, in the order of the file
 */
public record WorkflowDefinition(
    String name,
    @Nullable String description,
    @Nullable String start,
    Map<String, WorkflowNode> nodes) {

  /** Target that ends the run. */
  public static final String END = "end";

  /** Template name of the task of the run. */
  public static final String INPUT = "input";

  /**
   * Copies the nodes and keeps their order.
   */
  public WorkflowDefinition {
    nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
  }
}
