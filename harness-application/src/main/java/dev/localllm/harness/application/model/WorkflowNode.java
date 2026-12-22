package dev.localllm.harness.application.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.port.in.LoadSkillQuery;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;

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
 * @param onLimit id of the decision the run goes to instead of failing when this node has used
 *     up {@code maxVisits}, {@code null} to fail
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
    @Nullable WorkflowPosition position,
    @Nullable String onLimit) {

  /** Visits a node gets when {@code maxVisits} is absent. */
  public static final int DEFAULT_MAX_VISITS = 3;

  /** Any other tool may change files: also one of an MCP server, as nothing tells what it does. */
  private static final Set<String> READ_TOOLS = Set.of("read_file", "list_dir", "glob", "grep",
      "http_fetch", LoadSkillQuery.TOOL_NAME, SearchKnowledgeQuery.TOOL_NAME);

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
   * Finds the tools of the node that may change files or run commands.
   *
   * @return those tools, in the order of the file
   */
  public List<String> changingTools() {
    return tools.stream().filter(tool -> !READ_TOOLS.contains(tool)).toList();
  }
}
