package dev.localllm.harness.infrastructure.out.routing;

import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.infrastructure.out.console.ConsoleWorkflowOutputAdapter;

/**
 * The {@link WorkflowOutputPort} the services get: passes every change of a run to the
 * presentation the process runs with. The terminal by default; {@code harness serve} routes the
 * runs to the desktop client before it reads the first request.
 */
@Primary
@Component
public class RoutingWorkflowOutputAdapter implements WorkflowOutputPort {

  private volatile WorkflowOutputPort target;

  /**
   * Creates the router.
   *
   * @param console presentation used until another one is routed
   */
  public RoutingWorkflowOutputAdapter(ConsoleWorkflowOutputAdapter console) {
    this.target = console;
  }

  /**
   * Sends the following runs to another presentation.
   *
   * @param presentation the new target
   */
  public void route(WorkflowOutputPort presentation) {
    this.target = presentation;
  }

  @Override
  public void onRunChanged(WorkflowRun run, @Nullable String node) {
    target.onRunChanged(run, node);
  }

  @Override
  public void onNodeEvent(WorkflowRunId id, NodeEvent event) {
    target.onNodeEvent(id, event);
  }
}
