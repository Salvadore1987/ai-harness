package dev.localllm.harness.application.port.out;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Presents a running workflow.
 */
public interface WorkflowOutputPort {

  /**
   * Called after a snapshot was stored.
   *
   * @param run the snapshot
   * @param node the node whose state changed, {@code null} if only the run changed
   */
  void onRunChanged(WorkflowRun run, @Nullable String node);

  /**
   * Called for everything an agent does; texts come in fragments. Agent engines call it from
   * several threads.
   *
   * @param id the run
   * @param event the event
   */
  void onNodeEvent(WorkflowRunId id, NodeEvent event);
}
