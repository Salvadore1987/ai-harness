package dev.localllm.harness.application.service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.exception.WorkflowRunNotFoundException;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * The single run this process works on. It is prepared under the lock of the run, then executed
 * by {@link WorkflowRunner}, which frees the slot.
 */
public class WorkflowRunSlot {

  private final WorkflowRunPort runPort;
  private final ChatModelPort chatModelPort;
  private final AgentEnginePort agentEnginePort;
  private final TurnCancellation cancellation;
  private @Nullable Held held;

  /**
   * Creates the slot.
   *
   * @param runPort stored runs
   * @param chatModelPort language model whose active streams are cancelled
   * @param agentEnginePort agent engine whose turn is interrupted
   * @param cancellation counts the running turns of the process
   */
  public WorkflowRunSlot(WorkflowRunPort runPort, ChatModelPort chatModelPort,
      AgentEnginePort agentEnginePort, TurnCancellation cancellation) {
    this.runPort = runPort;
    this.chatModelPort = chatModelPort;
    this.agentEnginePort = agentEnginePort;
    this.cancellation = cancellation;
  }

  /**
   * Takes the slot for a new run and stores it.
   *
   * @param run the run
   * @throws WorkflowRunBusyException if the slot is taken
   */
  void begin(WorkflowRun run) {
    begin(run.id(), () -> run);
  }

  /**
   * Takes the slot for a stored run.
   *
   * @param id the run
   * @param change checks the last snapshot and makes the next one; a run that a lost process left
   *     is still {@code RUNNING} there
   * @throws WorkflowRunNotFoundException if there is no such run
   * @throws WorkflowRunBusyException if the slot is taken or another process has the run
   */
  void begin(WorkflowRunId id, UnaryOperator<WorkflowRun> change) {
    load(id);
    begin(id, () -> change.apply(load(id)));
  }

  private synchronized void begin(WorkflowRunId id, Supplier<WorkflowRun> prepare) {
    if (held != null) {
      throw new WorkflowRunBusyException(held.run.id());
    }
    WorkflowRunPort.Lock lock = runPort.lock(id);
    try {
      WorkflowRun run = prepare.get();
      runPort.save(run);
      held = new Held(run, lock, cancellation.forSingleTurn());
    } finally {
      if (held == null) {
        lock.close();
      }
    }
  }

  /**
   * Hands the prepared run over for its execution.
   *
   * @param id the run
   * @return the run, to be given back with {@link #release}
   * @throws WorkflowRunStateException if it was not prepared or is executed already
   */
  synchronized Held take(WorkflowRunId id) {
    Held prepared = held;
    if (prepared == null || prepared.taken || !prepared.run.id().equals(id)) {
      throw new WorkflowRunStateException(id, "nothing is prepared to run");
    }
    prepared.taken = true;
    return prepared;
  }

  /**
   * Frees the slot and the lock of the run.
   *
   * @param done the executed run
   */
  synchronized void release(Held done) {
    held = null;
    done.lock.close();
  }

  /**
   * Cancels the run of the slot.
   *
   * @param id the run
   * @return whether the slot holds it
   */
  boolean cancel(WorkflowRunId id) {
    Held current;
    synchronized (this) {
      current = held;
    }
    if (current == null || !current.run.id().equals(id)) {
      return false;
    }
    current.cancellation.request();
    chatModelPort.cancelActive();
    current.sessions.forEach(agentEnginePort::cancel);
    return true;
  }

  private WorkflowRun load(WorkflowRunId id) {
    return runPort.find(id).orElseThrow(() -> new WorkflowRunNotFoundException(id));
  }

  /** The run of the slot. */
  static final class Held {

    private final WorkflowRun run;
    private final WorkflowRunPort.Lock lock;
    private final TurnCancellation cancellation;
    private boolean taken;
    private final Set<SessionId> sessions = ConcurrentHashMap.newKeySet();

    private Held(WorkflowRun run, WorkflowRunPort.Lock lock, TurnCancellation cancellation) {
      this.run = run;
      this.lock = lock;
      this.cancellation = cancellation;
    }

    /** The prepared snapshot. */
    WorkflowRun run() {
      return run;
    }

    /** Cancellation of the whole run, shared by its parallel visits. */
    TurnCancellation cancellation() {
      return cancellation;
    }

    /** Opens the session of a visit, so that its engine can be cancelled. */
    SessionId newSession() {
      SessionId next = SessionId.newId();
      sessions.add(next);
      return next;
    }

    /** Forgets the session of an ended visit. */
    void endSession(SessionId session) {
      sessions.remove(session);
    }
  }
}
