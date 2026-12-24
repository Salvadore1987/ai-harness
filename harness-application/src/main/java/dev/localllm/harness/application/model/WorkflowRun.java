package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * Snapshot of a workflow run, enough to show it and to go on with it.
 *
 * @param id id of the run
 * @param definition the workflow as it was when the run started, or as a resume reloaded it
 * @param agents copies of the agents its nodes name, by name, taken together with the definition
 * @param scope where the file of the workflow lives, {@code null} for a run started before it was
 *     kept
 * @param revision revision of the file {@code definition} was read from, {@code null} as for
 *     {@code scope}
 * @param workingDirectory directory the agents work in
 * @param input task of the run
 * @param status state of the run
 * @param active nodes that work, wait or are next; those a stopped run goes on with
 * @param nodes states of the entered nodes by id, in the order of their first visit
 * @param result answer of the last node of a completed run
 * @param startedAt when the run was started
 * @param finishedAt when the run ended or was stopped, {@code null} while it goes on
 */
public record WorkflowRun(
    WorkflowRunId id,
    WorkflowDefinition definition,
    Map<String, StoredAgent> agents,
    @Nullable WorkflowScope scope,
    @Nullable String revision,
    Path workingDirectory,
    String input,
    WorkflowRunStatus status,
    List<String> active,
    Map<String, NodeState> nodes,
    @Nullable String result,
    Instant startedAt,
    @Nullable Instant finishedAt) {

  /**
   * Copies the collections and keeps their order.
   */
  public WorkflowRun {
    agents = Collections.unmodifiableMap(new LinkedHashMap<>(agents));
    active = List.copyOf(active);
    nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
  }

  /**
   * Finds the state of a node.
   *
   * @param node id of the node
   * @return its state, {@link NodeState#NEW} if the run has not entered it
   */
  public NodeState node(String node) {
    return nodes.getOrDefault(node, NodeState.NEW);
  }

  /**
   * Finds a node of the workflow.
   *
   * @param node id of an existing node
   * @return the node
   */
  public WorkflowNode definitionOf(String node) {
    return Objects.requireNonNull(definition.nodes().get(node), node);
  }

  /**
   * Finds the copy of the agent that works in a node.
   *
   * @param node a node of the workflow
   * @return the agent, {@code null} if the node names none
   */
  public @Nullable AgentDefinition agentOf(WorkflowNode node) {
    String name = node.agent();
    return name == null ? null
        : Objects.requireNonNull(Objects.requireNonNull(agents.get(name), name).definition(), name);
  }

  /**
   * Changes the state of a node.
   *
   * @param node id of the node
   * @param state its new state
   * @return the next snapshot
   */
  public WorkflowRun withNode(String node, NodeState state) {
    Map<String, NodeState> next = new LinkedHashMap<>(nodes);
    next.put(node, state);
    return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input, status,
        active, next, result, startedAt, finishedAt);
  }

  /**
   * Changes the state of the run; the active nodes stay.
   *
   * @param next the new state
   * @param stoppedAt when the run stopped, {@code null} if it goes on
   * @return the next snapshot
   */
  public WorkflowRun withStatus(WorkflowRunStatus next, @Nullable Instant stoppedAt) {
    return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input, next,
        active, nodes, result, startedAt, stoppedAt);
  }

  /**
   * Completes a node and follows its outcome to the next nodes or to the end. Several targets
   * start parallel branches; their join becomes active when no other node is.
   *
   * @param node id of the active node
   * @param state its completed state
   * @param now current time
   * @return the next snapshot
   */
  public WorkflowRun leave(String node, NodeState state, Instant now) {
    List<String> targets = Objects.requireNonNull(
        definitionOf(node).outcomes().get(state.outcome()), "outcome");
    if (targets.contains(WorkflowDefinition.END)) {
      // The validator keeps the end out of branches, so nothing else is active.
      return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input,
          WorkflowRunStatus.COMPLETED, List.of(), withNode(node, state).nodes(), state.answer(),
          startedAt, now);
    }
    List<String> next = new ArrayList<>(active);
    next.remove(node);
    boolean alone = next.isEmpty();
    targets.stream().distinct()
        .filter(target -> alone || definitionOf(target).type() != WorkflowNodeType.JOIN)
        .filter(target -> !next.contains(target))
        .forEach(next::add);
    return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input,
        WorkflowRunStatus.RUNNING, next, withNode(node, state).nodes(), null, startedAt, null);
  }

  /**
   * Sends the run from a node that used up its visits to its {@code onLimit} node. As on resume,
   * every node gets its whole limit again: the loop may go on once the target lets it.
   *
   * @param node id of the active node
   * @param target id of the node to go to
   * @return the next snapshot
   */
  public WorkflowRun redirected(String node, String target) {
    List<String> next = new ArrayList<>(active);
    next.replaceAll(id -> id.equals(node) ? target : id);
    return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input, status,
        next.stream().distinct().toList(), resumed().nodes(), result, startedAt, finishedAt);
  }

  /**
   * Finds the decisions the run waits for.
   *
   * @return ids of the active nodes that wait, in order
   */
  public List<String> waiting() {
    return active.stream().filter(node -> node(node).status() == NodeStatus.WAITING).toList();
  }

  /**
   * Takes another version of the workflow file and of its agents; the states of the nodes stay.
   *
   * @param workflow the file read again
   * @param copies the agents its nodes name, by name
   * @return the next snapshot
   */
  public WorkflowRun reloaded(StoredWorkflow workflow, Map<String, StoredAgent> copies) {
    return new WorkflowRun(id, Objects.requireNonNull(workflow.definition(), "definition"),
        copies, workflow.scope(), workflow.revision(), workingDirectory, input, status, active,
        nodes, result, startedAt, finishedAt);
  }

  /**
   * Goes on with the active nodes; every node may use its whole visit limit again.
   *
   * @return the next snapshot
   */
  public WorkflowRun resumed() {
    Map<String, NodeState> next = new LinkedHashMap<>();
    nodes.forEach((node, state) -> next.put(node, state.resumed()));
    return new WorkflowRun(id, definition, agents, scope, revision, workingDirectory, input,
        WorkflowRunStatus.RUNNING, active, next, null, startedAt, null);
  }
}
