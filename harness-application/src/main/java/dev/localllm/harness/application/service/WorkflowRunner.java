package dev.localllm.harness.application.service;

import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.VisitLoop;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Moves a prepared run from node to node until it ends, stops or waits for the user. The
 * branches of a fork run at once, each on a virtual thread; this thread alone changes and stores
 * the snapshot, before and after every visit. When a branch fails, the others work on to their
 * join and the run stops then. When a save fails, no further node starts and the run can be
 * resumed as an interrupted one.
 */
public class WorkflowRunner {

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
    try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
      return new Execution(held, threads).run();
    } finally {
      slot.release(held);
    }
  }

  /** One execution of a run; lives on the thread that called {@link #run}. */
  private final class Execution {

    private final WorkflowRunSlot.Held held;
    private final CompletionService<Visited> visits;
    private final Set<String> busy = new HashSet<>();
    private final Set<String> halted = new HashSet<>();
    /**
     * Loops that sent the run to a node by {@code onLimit}, by that node.
     * shortcut: kept in memory, so a decision entered after a restart asks without the loop;
     * store it in the snapshot if that matters.
     */
    private final Map<String, VisitLoop> loops = new HashMap<>();
    private WorkflowRun run;

    private Execution(WorkflowRunSlot.Held held, ExecutorService threads) {
      this.held = held;
      this.visits = new ExecutorCompletionService<>(threads);
      this.run = held.run();
    }

    WorkflowRun run() {
      try {
        outputPort.onRunChanged(run, null);
        boolean interrupted = false;
        while (run.status() == WorkflowRunStatus.RUNNING) {
          String next = ready();
          if (next != null) {
            enter(next);
          } else if (busy.isEmpty()) {
            WorkflowRunStatus status = settled();
            store(run.withStatus(status,
                status == WorkflowRunStatus.WAITING ? null : clock.instant()), null);
          } else {
            try {
              leave(visits.take());
            } catch (InterruptedException e) {
              interrupted = true;
              slot.cancel(run.id());
            }
          }
        }
        if (interrupted) {
          Thread.currentThread().interrupt();
        }
        return run;
      } catch (RuntimeException | Error e) {
        // The branches still at work must not outlive a run that cannot be stored.
        slot.cancel(run.id());
        throw e;
      }
    }

    /** An active node to enter now, unless the run is cancelled. */
    private @Nullable String ready() {
      if (held.cancellation().isRequested()) {
        return null;
      }
      return run.active().stream()
          .filter(node -> !busy.contains(node) && !halted.contains(node))
          .filter(node -> run.node(node).status() != NodeStatus.WAITING)
          .findFirst().orElse(null);
    }

    private void enter(String id) {
      WorkflowNode node = run.definitionOf(id);
      NodeState state = run.node(id);
      int limit = Objects.requireNonNullElse(node.maxVisits(), WorkflowNode.DEFAULT_MAX_VISITS);
      String onLimit = node.onLimit();
      if (state.visits() - state.visitsBeforeResume() >= limit && onLimit != null) {
        loops.put(onLimit, VisitLoop.of(run, id));
        // It changes the whole run, the limits of all nodes, rather than the state of one node.
        store(run.redirected(id, onLimit), null);
        return;
      }
      if (state.visits() - state.visitsBeforeResume() >= limit) {
        halted.add(id);
        fail(id, state, new NodeFailure(Reason.VISIT_LIMIT,
            "The node may be visited " + limit + " times"));
        return;
      }
      switch (node.type()) {
        case DECISION -> store(run.withNode(id, state.asking(question(id, node))), id);
        case JOIN -> store(run.leave(id, state.passed(node.outcomes().keySet().iterator().next()),
            clock.instant()), id);
        case AGENT -> {
          store(run.withNode(id, state.started()), id);
          busy.add(id);
          NodeVisit visit = new NodeVisit(held.newSession(), run.workingDirectory(), node,
              run.agentOf(node), values());
          int number = run.node(id).visits();
          visits.submit(() -> work(id, number, visit));
        }
      }
    }

    /** The prompt of a decision; one reached by a used-up limit tells the loop after it. */
    private String question(String id, WorkflowNode node) {
      String text =
          new PromptTemplate(Objects.requireNonNullElse(node.prompt(), "")).render(values());
      VisitLoop loop = loops.remove(id);
      return loop == null ? text : text + "\n\n" + loop.text();
    }

    /** Runs on the thread of the branch. */
    private Visited work(String id, int number, NodeVisit visit) {
      try (NodeFeed feed = new NodeFeed(run.id(), id, number, runPort, outputPort)) {
        return new Visited(id, nodeExecutor.execute(visit, feed, held.cancellation()), null);
      } catch (RuntimeException e) {
        return new Visited(id, null, e);
      } finally {
        held.endSession(visit.sessionId());
      }
    }

    private void leave(Future<Visited> done) {
      Visited visited = join(done);
      String id = visited.node();
      busy.remove(id);
      NodeResult result = visited.result();
      RuntimeException error = visited.error();
      if (result != null && result.outcome() != null) {
        store(run.leave(id, run.node(id).completed(result), clock.instant()), id);
        return;
      }
      halted.add(id);
      // A cancelled call may also end with an error of the provider.
      if (error == null || held.cancellation().isRequested()) {
        store(run.withNode(id, run.node(id).stopped(NodeStatus.CANCELLED, null)), id);
      } else {
        fail(id, run.node(id), failure(error));
      }
    }

    /** Stops a node with a failure and keeps the failure in the feed. */
    private void fail(String id, NodeState state, NodeFailure failure) {
      NodeEvent event = new NodeEvent(id, state.visits(), NodeEvent.Kind.FAILURE, null, null,
          null, failure, null);
      runPort.append(run.id(), event);
      outputPort.onNodeEvent(run.id(), event);
      store(run.withNode(id, state.stopped(NodeStatus.FAILED, failure)), id);
    }

    /** The state of a run in which no node can be entered and none works. */
    private WorkflowRunStatus settled() {
      if (held.cancellation().isRequested()) {
        return WorkflowRunStatus.CANCELLED;
      }
      if (!halted.isEmpty()) {
        return halted.stream().anyMatch(id -> run.node(id).status() == NodeStatus.FAILED)
            ? WorkflowRunStatus.FAILED : WorkflowRunStatus.CANCELLED;
      }
      return WorkflowRunStatus.WAITING;
    }

    private Map<String, String> values() {
      Map<String, String> values = new HashMap<>();
      run.nodes().forEach((id, state) -> {
        if (state.answer() != null) {
          values.put(id, state.answer());
        }
      });
      values.put(WorkflowDefinition.INPUT, run.input());
      return values;
    }

    private void store(WorkflowRun next, @Nullable String node) {
      runPort.save(next);
      run = next;
      outputPort.onRunChanged(next, node);
    }
  }

  private static Visited join(Future<Visited> done) {
    try {
      return done.get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (ExecutionException e) {
      // work() catches runtime errors, so only an Error is left.
      throw (Error) e.getCause();
    }
  }

  private static NodeFailure failure(RuntimeException error) {
    return new NodeFailure(
        error instanceof WorkflowNodeFailedException failed ? failed.getReason() : Reason.ERROR,
        Objects.requireNonNullElse(error.getMessage(), error.getClass().getSimpleName()));
  }

  /** How a visit ended: with a result, or with an error. */
  private record Visited(String node, @Nullable NodeResult result,
      @Nullable RuntimeException error) {
  }
}
