package dev.localllm.harness.application.service;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Moves a prepared run from node to node until it ends, stops or waits for the user. The
 * snapshot is stored before and after every visit; when that fails, no further node starts and
 * the run can be resumed as an interrupted one.
 */
public class WorkflowRunner {

  private static final int DEFAULT_MAX_VISITS = 3;

  private final WorkflowRunSlot slot;
  private final NodeExecutor nodeExecutor;
  private final WorkflowRunPort runPort;
  private final WorkflowOutputPort outputPort;
  private final Clock clock;

  /**
   * Creates the runner.
   *
   * @param slot holds the prepared run
   * @param nodeExecutor runs the agents
   * @param runPort stores the snapshots and the feed
   * @param outputPort presents the run
   * @param clock source of the time
   */
  public WorkflowRunner(WorkflowRunSlot slot, NodeExecutor nodeExecutor, WorkflowRunPort runPort,
      WorkflowOutputPort outputPort, Clock clock) {
    this.slot = slot;
    this.nodeExecutor = nodeExecutor;
    this.runPort = runPort;
    this.outputPort = outputPort;
    this.clock = clock;
  }

  /**
   * Executes the prepared run.
   *
   * @param id the run
   * @return the last snapshot, which is not {@code RUNNING}
   */
  public WorkflowRun run(WorkflowRunId id) {
    WorkflowRunSlot.Held held = slot.take(id);
    try {
      WorkflowRun run = held.run();
      outputPort.onRunChanged(run, null);
      while (run.status() == WorkflowRunStatus.RUNNING) {
        String node = run.active().getFirst();
        run = held.cancellation().isRequested()
            ? store(run.withStatus(WorkflowRunStatus.CANCELLED, clock.instant()), null)
            : visit(run, node, held);
      }
      return run;
    } finally {
      slot.release(held);
    }
  }

  private WorkflowRun visit(WorkflowRun run, String id, WorkflowRunSlot.Held held) {
    WorkflowNode node = run.definitionOf(id);
    NodeState state = run.node(id);
    int limit = Objects.requireNonNullElse(node.maxVisits(), DEFAULT_MAX_VISITS);
    if (state.visits() - state.visitsBeforeResume() >= limit) {
      return store(stopped(run, id, NodeStatus.FAILED, new NodeFailure(Reason.VISIT_LIMIT,
          "The node may be visited " + limit + " times")), id);
    }
    if (node.type() == WorkflowNodeType.DECISION) {
      String question = new PromptTemplate(Objects.requireNonNullElse(node.prompt(), ""))
          .render(values(run));
      return store(run.withNode(id, state.asking(question))
          .withStatus(WorkflowRunStatus.WAITING, null), id);
    }
    return finish(store(run.withNode(id, state.started()), id), id, held);
  }

  private WorkflowRun finish(WorkflowRun run, String id, WorkflowRunSlot.Held held) {
    WorkflowRun next;
    try {
      NodeResult result = work(run, id, held);
      next = result.outcome() == null ? stopped(run, id, NodeStatus.CANCELLED, null)
          : run.leave(id, run.node(id).completed(result), clock.instant());
    } catch (RuntimeException e) {
      // A cancelled call may also end with an error of the provider.
      next = held.cancellation().isRequested() ? stopped(run, id, NodeStatus.CANCELLED, null)
          : stopped(run, id, NodeStatus.FAILED, failure(e));
    }
    return store(next, id);
  }

  private NodeResult work(WorkflowRun run, String id, WorkflowRunSlot.Held held) {
    try (NodeFeed feed = new NodeFeed(run.id(), id, run.node(id).visits(), runPort, outputPort)) {
      return nodeExecutor.execute(new NodeVisit(held.newSession(), run.workingDirectory(),
          run.definitionOf(id), values(run)), feed, held.cancellation());
    }
  }

  private static Map<String, String> values(WorkflowRun run) {
    Map<String, String> values = new HashMap<>();
    run.nodes().forEach((id, state) -> {
      if (state.answer() != null) {
        values.put(id, state.answer());
      }
    });
    values.put(WorkflowDefinition.INPUT, run.input());
    return values;
  }

  private WorkflowRun stopped(WorkflowRun run, String id, NodeStatus status,
      @Nullable NodeFailure failure) {
    return run.withNode(id, run.node(id).stopped(status, failure)).withStatus(
        status == NodeStatus.FAILED ? WorkflowRunStatus.FAILED : WorkflowRunStatus.CANCELLED,
        clock.instant());
  }

  private static NodeFailure failure(RuntimeException error) {
    return new NodeFailure(
        error instanceof WorkflowNodeFailedException failed ? failed.getReason() : Reason.ERROR,
        Objects.requireNonNullElse(error.getMessage(), error.getClass().getSimpleName()));
  }

  private WorkflowRun store(WorkflowRun run, @Nullable String node) {
    runPort.save(run);
    outputPort.onRunChanged(run, node);
    return run;
  }
}
