package dev.localllm.harness.application.fixture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Workflow runs kept in memory. It can lose a snapshot, as a process that ends does.
 */
public final class InMemoryWorkflowRunPort implements WorkflowRunPort {

  private final Map<WorkflowRunId, WorkflowRun> runs = new HashMap<>();
  private final Map<WorkflowRunId, List<NodeEvent>> events = new HashMap<>();
  private final Set<WorkflowRunId> locked = new HashSet<>();
  private int savesBeforeFailure = -1;

  /**
   * Fails one save after the given number of successful ones.
   *
   * @param saves saves that still work
   */
  public void failAfter(int saves) {
    savesBeforeFailure = saves;
  }

  /**
   * Tells whether the failure of {@link #failAfter} is still to come.
   *
   * @return whether no save has failed
   */
  public boolean failurePending() {
    return savesBeforeFailure >= 0;
  }

  @Override
  public synchronized Lock lock(WorkflowRunId id) {
    if (!locked.add(id)) {
      throw new WorkflowRunBusyException(id);
    }
    return () -> locked.remove(id);
  }

  @Override
  public synchronized void save(WorkflowRun run) {
    if (savesBeforeFailure >= 0 && savesBeforeFailure-- == 0) {
      throw new UncheckedIOException(new IOException("disk full"));
    }
    runs.put(run.id(), run);
  }

  @Override
  public synchronized Optional<WorkflowRun> find(WorkflowRunId id) {
    return Optional.ofNullable(runs.get(id)).map(run ->
        run.status() == WorkflowRunStatus.RUNNING && !locked.contains(id)
            ? run.withStatus(WorkflowRunStatus.INTERRUPTED, null) : run);
  }

  @Override
  public List<WorkflowRun> list() {
    return runs.keySet().stream().flatMap(id -> find(id).stream())
        .sorted((a, b) -> b.id().toString().compareTo(a.id().toString())).toList();
  }

  @Override
  public synchronized void append(WorkflowRunId id, NodeEvent event) {
    events.computeIfAbsent(id, key -> new ArrayList<>()).add(event);
  }

  @Override
  public synchronized List<NodeEvent> events(WorkflowRunId id) {
    return List.copyOf(events.getOrDefault(id, List.of()));
  }

  @Override
  public synchronized boolean delete(WorkflowRunId id) {
    if (locked.contains(id)) {
      throw new WorkflowRunBusyException(id);
    }
    events.remove(id);
    return runs.remove(id) != null;
  }
}
