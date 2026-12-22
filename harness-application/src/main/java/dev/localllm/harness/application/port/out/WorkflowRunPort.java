package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Stored workflow runs: the last snapshot and the feed of every run.
 */
public interface WorkflowRunPort {

  /**
   * Makes this process the only one that may change a run.
   *
   * @param id the run, maybe a new one
   * @return the lock, held until it is closed
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException if the run is
   *     locked already
   */
  Lock lock(WorkflowRunId id);

  /**
   * Replaces the snapshot of a run at once: a lost process leaves the old or the new one.
   *
   * @param run the snapshot of a locked run
   */
  void save(WorkflowRun run);

  /**
   * Reads a run.
   *
   * @param id the run
   * @return its last snapshot, empty if there is none or it cannot be read; a {@code RUNNING} run
   *     nobody holds the lock of is {@code INTERRUPTED}
   */
  Optional<WorkflowRun> find(WorkflowRunId id);

  /**
   * Lists all runs.
   *
   * @return snapshots as {@link #find} returns them, the newest run first
   */
  List<WorkflowRun> list();

  /**
   * Adds an event to the feed of a run.
   *
   * @param id the locked run
   * @param event the event
   */
  void append(WorkflowRunId id, NodeEvent event);

  /**
   * Reads the feed of a run.
   *
   * @param id the run
   * @return events in their order; those that cannot be read are left out
   */
  List<NodeEvent> events(WorkflowRunId id);

  /**
   * Deletes a run with its feed.
   *
   * @param id the run
   * @return whether there was one
   * @throws dev.localllm.harness.application.exception.WorkflowRunBusyException if the run is
   *     locked
   */
  boolean delete(WorkflowRunId id);

  /** The right to change a run. */
  interface Lock extends AutoCloseable {

    @Override
    void close();
  }
}
