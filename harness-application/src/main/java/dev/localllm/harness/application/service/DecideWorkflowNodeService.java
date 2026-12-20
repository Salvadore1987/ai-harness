package dev.localllm.harness.application.service;

import java.time.Clock;

import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.in.DecideWorkflowNodeUseCase;

/**
 * Stores the decision of the user and lets the run go on.
 */
public class DecideWorkflowNodeService implements DecideWorkflowNodeUseCase {

  private final WorkflowRunSlot slot;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param slot the run of this process
   * @param clock source of the time
   */
  public DecideWorkflowNodeService(
      WorkflowRunSlot slot,
      Clock clock) {
    this.slot = slot;
    this.clock = clock;
  }

  @Override
  public void execute(DecideWorkflowNodeCommand command) {
    slot.begin(command.runId(), run -> {
      String node = command.node();
      if (run.status() != WorkflowRunStatus.WAITING || !run.active().contains(node)) {
        throw new WorkflowRunStateException(run.id(), "node " + node + " does not wait");
      }
      if (!run.definitionOf(node).outcomes().containsKey(command.outcome())) {
        throw new WorkflowRunStateException(run.id(),
            "node " + node + " has no outcome " + command.outcome());
      }
      return run.leave(node, run.node(node).decided(command.outcome(), command.comment()),
          clock.instant());
    });
  }
}
