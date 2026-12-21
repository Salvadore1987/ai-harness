package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;

/**
 * Records what a running workflow shows.
 */
public final class RecordingWorkflowOutputPort implements WorkflowOutputPort {

  private final List<String> changes = new ArrayList<>();
  private final List<NodeEvent> events = new ArrayList<>();

  @Override
  public synchronized void onRunChanged(WorkflowRun run, @Nullable String node) {
    changes.add(run.status() + (node == null ? "" : " " + node + " " + run.node(node).status()));
  }

  @Override
  public synchronized void onNodeEvent(WorkflowRunId id, NodeEvent event) {
    events.add(event);
  }

  /**
   * Changes of the run.
   *
   * @return state of the run, then the changed node with its state
   */
  public synchronized List<String> changes() {
    return List.copyOf(changes);
  }

  /**
   * Events of the agents.
   *
   * @return events in order
   */
  public synchronized List<NodeEvent> events() {
    return List.copyOf(events);
  }
}
