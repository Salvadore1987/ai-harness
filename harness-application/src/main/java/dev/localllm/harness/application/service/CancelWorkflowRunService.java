package dev.localllm.harness.application.service;

import java.time.Clock;
import java.util.Optional;

import dev.localllm.harness.application.dto.command.CancelWorkflowRunCommand;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.in.CancelWorkflowRunUseCase;
import dev.localllm.harness.application.port.out.WorkflowRunPort;

/**
 * Cancels the run of this process, or a stored one that waits for a decision.
 */
public class CancelWorkflowRunService implements CancelWorkflowRunUseCase {

  private final WorkflowRunSlot slot;
  private final WorkflowRunPort runPort;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param slot the run of this process
   * @param runPort stored runs
   * @param clock source of the time
   */
  public CancelWorkflowRunService(
      WorkflowRunSlot slot,
      WorkflowRunPort runPort,
      Clock clock) {
    this.slot = slot;
    this.runPort = runPort;
    this.clock = clock;
  }

  @Override
  public boolean execute(CancelWorkflowRunCommand command) {
    return slot.cancel(command.runId())
        || (isWaiting(command.runId()) && stop(command.runId()));
  }

  private boolean isWaiting(WorkflowRunId id) {
    return runPort.find(id).filter(run -> run.status() == WorkflowRunStatus.WAITING).isPresent();
  }

  private boolean stop(WorkflowRunId id) {
    try (WorkflowRunPort.Lock _ = runPort.lock(id)) {
      // The decision may have been made before the lock was taken.
      Optional<WorkflowRun> waiting =
          runPort.find(id).filter(run -> run.status() == WorkflowRunStatus.WAITING);
      waiting.ifPresent(run -> {
        WorkflowRun stopped = run;
        for (String node : run.waiting()) {
          stopped = stopped.withNode(node, run.node(node).stopped(NodeStatus.CANCELLED, null));
        }
        runPort.save(stopped.withStatus(WorkflowRunStatus.CANCELLED, clock.instant()));
      });
      return waiting.isPresent();
    }
  }
}
