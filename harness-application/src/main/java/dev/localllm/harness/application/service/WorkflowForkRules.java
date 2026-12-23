package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;

/**
 * Rules of parallel branches: the branches of a fork are separate, meet in a join of their own
 * and at most one of them changes files. They rule out deadlocks and races for files.
 */
final class WorkflowForkRules {

  private final WorkflowGraph graph;
  private final @Nullable String start;
  private final Map<String, StoredAgent> agents;
  private final List<WorkflowProblem> problems = new ArrayList<>();
  private final Set<String> forkedJoins = new HashSet<>();

  private WorkflowForkRules(WorkflowDefinition definition, Map<String, StoredAgent> agents) {
    this.graph = new WorkflowGraph(definition.nodes());
    this.start = definition.start();
    this.agents = agents;
  }

  /**
   * Checks every fork and join of a workflow.
   *
   * @param definition the workflow
   * @param agents the agents its nodes name, by name
   * @return broken rules
   */
  static List<WorkflowProblem> check(WorkflowDefinition definition,
      Map<String, StoredAgent> agents) {
    WorkflowForkRules rules = new WorkflowForkRules(definition, agents);
    definition.nodes().forEach((id, node) -> node.outcomes().forEach((outcome, targets) -> {
      Set<String> existing = rules.graph.targets(targets);
      if (existing.size() > 1) {
        rules.checkFork(id, outcome, existing);
      }
    }));
    definition.nodes().keySet().stream()
        .filter(id -> rules.graph.isJoin(id) && !rules.forkedJoins.contains(id))
        .forEach(id -> rules.report(Kind.JOIN_WITHOUT_FORK, id, null));
    return rules.problems;
  }

  private void checkFork(String fork, String outcome, Set<String> targets) {
    List<Branch> branches = targets.stream().map(this::branch).toList();
    branches.forEach(branch -> forkedJoins.addAll(branch.joins()));
    Kind broken = brokenStructure(fork, branches);
    if (broken != null) {
      report(broken, fork, outcome);
      return;
    }
    checkEntries(fork, outcome, branches);
    checkJoin(branches);
    if (branches.stream().filter(this::changesFiles).count() > 1) {
      report(Kind.PARALLEL_WRITERS, fork, outcome);
    }
  }

  /** The first rule broken by the shape of the branches; the others make no sense without it. */
  private @Nullable Kind brokenStructure(String fork, List<Branch> branches) {
    if (branches.stream().anyMatch(branch -> graph.isJoin(branch.first()))) {
      return Kind.EMPTY_BRANCH;
    }
    if (branches.stream().anyMatch(branch -> branch.nodes().contains(fork)
        || branch.nodes().contains(WorkflowDefinition.END))) {
      return Kind.BRANCH_LEAVES_FORK;
    }
    if (branches.stream().flatMap(branch -> branch.nodes().stream()).anyMatch(this::forks)) {
      return Kind.NESTED_FORK;
    }
    Set<String> seen = new HashSet<>();
    if (!branches.stream().flatMap(branch -> branch.nodes().stream()).allMatch(seen::add)) {
      return Kind.SHARED_BRANCH_NODE;
    }
    boolean meet = branches.stream().allMatch(branch -> branch.joins().size() == 1)
        && branches.stream().map(Branch::joins).distinct().count() == 1;
    return meet ? null : Kind.BRANCHES_DO_NOT_MEET;
  }

  private void checkEntries(String fork, String outcome, List<Branch> branches) {
    for (Branch branch : branches) {
      if (start != null && branch.nodes().contains(start)) {
        report(Kind.BRANCH_ENTERED_FROM_OUTSIDE, start, null);
      }
      graph.nodes().forEach((id, node) -> {
        if (!branch.nodes().contains(id)) {
          node.outcomes().forEach((name, targets) -> {
            boolean own = id.equals(fork) && name.equals(outcome);
            targets.stream().distinct()
                .filter(target -> branch.nodes().contains(target))
                .filter(target -> !own || !target.equals(branch.first()))
                .forEach(target -> report(Kind.BRANCH_ENTERED_FROM_OUTSIDE, target, id));
          });
        }
      });
    }
  }

  private void checkJoin(List<Branch> branches) {
    String join = branches.getFirst().joins().iterator().next();
    Set<String> inside = branches.stream().flatMap(branch -> branch.nodes().stream())
        .collect(Collectors.toSet());
    graph.nodes().keySet().stream()
        .filter(id -> !inside.contains(id) && graph.successors(id).contains(join))
        .forEach(id -> report(Kind.JOIN_ENTERED_FROM_OUTSIDE, join, id));
  }

  private Branch branch(String first) {
    Set<String> nodes = new LinkedHashSet<>(graph.reachable(first, graph::isJoin));
    Set<String> joins = nodes.stream().filter(graph::isJoin).collect(Collectors.toSet());
    nodes.removeAll(joins);
    return new Branch(first, nodes, joins);
  }

  private boolean forks(String id) {
    WorkflowNode node = graph.nodes().get(id);
    return node != null && node.outcomes().values().stream()
        .anyMatch(outcome -> graph.targets(outcome).size() > 1);
  }

  private boolean changesFiles(Branch branch) {
    Map<String, WorkflowNode> nodes = graph.nodes();
    return branch.nodes().stream().map(nodes::get)
        .anyMatch(node -> node != null && node.changesFiles(agent(node)));
  }

  private @Nullable AgentDefinition agent(WorkflowNode node) {
    StoredAgent agent = node.agent() == null ? null : agents.get(node.agent());
    return agent == null ? null : agent.definition();
  }

  private void report(Kind kind, String node, @Nullable String detail) {
    WorkflowProblem problem = new WorkflowProblem(kind, node, detail);
    if (!problems.contains(problem)) {
      problems.add(problem);
    }
  }

  /** Nodes from a target of a fork up to the joins it reaches. */
  private record Branch(String first, Set<String> nodes, Set<String> joins) {
  }
}
