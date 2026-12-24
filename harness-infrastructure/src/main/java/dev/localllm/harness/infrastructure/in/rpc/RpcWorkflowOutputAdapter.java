package dev.localllm.harness.infrastructure.in.rpc;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;
import dev.localllm.harness.infrastructure.out.workflow.LogWorkflowOutputAdapter;

/**
 * Presents the runs of the desktop client as {@code workflow.run.changed} and
 * {@code workflow.run.event} notifications, and logs their states.
 *
 * <p>The snapshot that stops a run is held back: {@link RpcWorkflowRuns} sends it with
 * {@link #sendStopped} once the run has freed the process, so that the client may decide, resume
 * or chat as soon as it arrives.
 */
@Component
public class RpcWorkflowOutputAdapter implements WorkflowOutputPort {

  private final RpcConnection connection;
  private final RpcNotifier notifier;
  private final RpcWorkflowMapper mapper;
  private final LogWorkflowOutputAdapter log;
  private @Nullable Stopped stopped;

  /**
   * Creates the adapter.
   *
   * @param connection tells whether the client can show the work of called agents
   * @param notifier sends the notifications
   * @param mapper builds their params
   * @param log writes the states to the log
   */
  public RpcWorkflowOutputAdapter(RpcConnection connection, RpcNotifier notifier,
      RpcWorkflowMapper mapper, LogWorkflowOutputAdapter log) {
    this.connection = connection;
    this.notifier = notifier;
    this.mapper = mapper;
    this.log = log;
  }

  @Override
  public void onRunChanged(WorkflowRun run, @Nullable String node) {
    log.onRunChanged(run, node);
    if (run.status() == WorkflowRunStatus.RUNNING) {
      notifier.notify("workflow.run.changed", mapper.toRunChanged(run, node));
      return;
    }
    synchronized (this) {
      stopped = new Stopped(run, node);
    }
  }

  @Override
  public void onNodeEvent(WorkflowRunId id, NodeEvent event) {
    if (event.subAgent() == null || connection.isAgentsShown()) {
      notifier.notify("workflow.run.event", mapper.toRunEvent(id, event));
    }
  }

  /**
   * Sends the snapshot that stopped the last run, if it is held back.
   */
  public void sendStopped() {
    Stopped last;
    synchronized (this) {
      last = stopped;
      stopped = null;
    }
    if (last != null) {
      notifier.notify("workflow.run.changed", mapper.toRunChanged(last.run(), last.node()));
    }
  }

  private record Stopped(WorkflowRun run, @Nullable String node) {
  }
}
