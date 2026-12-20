package dev.localllm.harness.application.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;

/**
 * Links of a workflow. Targets that do not exist are left out, so a draft can be examined too.
 *
 * @param nodes nodes by id
 */
record WorkflowGraph(Map<String, WorkflowNode> nodes) {

  boolean isJoin(String id) {
    WorkflowNode node = nodes.get(id);
    return node != null && node.type() == WorkflowNodeType.JOIN;
  }

  /** Existing targets of an outcome, each once. */
  Set<String> targets(List<String> outcome) {
    Set<String> targets = new LinkedHashSet<>(outcome);
    targets.removeIf(id -> !WorkflowDefinition.END.equals(id) && !nodes.containsKey(id));
    return targets;
  }

  /** Nodes the node leads to, and maybe the end. */
  Set<String> successors(String id) {
    Set<String> successors = new LinkedHashSet<>();
    WorkflowNode node = nodes.get(id);
    if (node != null) {
      node.outcomes().values().forEach(outcome -> successors.addAll(targets(outcome)));
    }
    return successors;
  }

  /** The node and all it leads to; nodes that match {@code last} are not followed further. */
  Set<String> reachable(String from, Predicate<String> last) {
    Set<String> seen = new LinkedHashSet<>(Set.of(from));
    Deque<String> queue = new ArrayDeque<>(seen);
    while (!queue.isEmpty()) {
      String id = queue.remove();
      if (!last.test(id)) {
        successors(id).stream().filter(seen::add).forEach(queue::add);
      }
    }
    return seen;
  }
}
