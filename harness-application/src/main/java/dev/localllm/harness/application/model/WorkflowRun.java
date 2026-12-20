package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.time.Instant;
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
 * @param definition the workflow as it was when the run started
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
   * Changes the state of a node.
   *
   * @param node id of the node
   * @param state its new state
   * @return the next snapshot
   */
  public WorkflowRun withNode(String node, NodeState state) {
    Map<String, NodeState> next = new LinkedHashMap<>(nodes);
    next.put(node, state);
    return new WorkflowRun(id, definition, workingDirectory, input, status, active, next, result,
        startedAt, finishedAt);
  }

  /**
   * Changes the state of the run; the active nodes stay.
   *
   * @param next the new state
   * @param stoppedAt when the run stopped, {@code null} if it goes on
   * @return the next snapshot
   */
  public WorkflowRun withStatus(WorkflowRunStatus next, @Nullable Instant stoppedAt) {
    return new WorkflowRun(id, definition, workingDirectory, input, next, active, nodes, result,
        startedAt, stoppedAt);
  }

  /**
   * Completes a node and follows its outcome to the next node or to the end.
   *
   * @param node id of the active node
   * @param state its completed state
   * @param now current time
   * @return the next snapshot
   */
  public WorkflowRun leave(String node, NodeState state, Instant now) {
    // shortcut: an outcome leads to one node, follow all its targets when forks can run (W6).
    String target = Objects.requireNonNull(
        definitionOf(node).outcomes().get(state.outcome()), "outcome").getFirst();
    boolean end = WorkflowDefinition.END.equals(target);
    return new WorkflowRun(id, definition, workingDirectory, input,
        end ? WorkflowRunStatus.COMPLETED : WorkflowRunStatus.RUNNING,
        end ? List.of() : List.of(target), withNode(node, state).nodes(),
        end ? state.answer() : null, startedAt, end ? now : null);
  }

  /**
   * Goes on with the active nodes; every node may use its whole visit limit again.
   *
   * @return the next snapshot
   */
  public WorkflowRun resumed() {
    Map<String, NodeState> next = new LinkedHashMap<>();
    nodes.forEach((node, state) -> next.put(node, state.resumed()));
    return new WorkflowRun(id, definition, workingDirectory, input, WorkflowRunStatus.RUNNING,
        active, next, null, startedAt, null);
  }
}
