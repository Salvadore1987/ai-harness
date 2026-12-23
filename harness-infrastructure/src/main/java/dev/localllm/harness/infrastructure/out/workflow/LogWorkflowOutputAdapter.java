package dev.localllm.harness.infrastructure.out.workflow;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;

/**
 * Writes the states of runs and nodes to the log, without prompts and answers.
 */
@Component
public class LogWorkflowOutputAdapter implements WorkflowOutputPort {

  private static final Logger log = LoggerFactory.getLogger(LogWorkflowOutputAdapter.class);

  @Override
  public void onRunChanged(WorkflowRun run, @Nullable String node) {
    if (node == null) {
      log.info("Workflow run {}: {}", run.id(), run.status());
      return;
    }
    WorkflowNode definition = run.definitionOf(node);
    AgentDefinition agent = run.agentOf(definition);
    NodeState state = run.node(node);
    NodeFailure failure = state.failure();
    log.info("Workflow run {}: {}, node {} ({} {}) visit {}: {} {}, {}, {}", run.id(),
        run.status(), node, agent == null ? definition.provider() : agent.provider(),
        agent == null ? definition.model() : agent.model(), state.visits(), state.status(),
        failure == null ? "" : failure.reason(), state.usage(), state.elapsed());
  }

  @Override
  public void onNodeEvent(WorkflowRunId id, NodeEvent event) {
    // The feed has the texts of the project, they stay out of the log.
  }
}
