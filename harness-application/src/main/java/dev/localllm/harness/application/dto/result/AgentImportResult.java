package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Agent read from a file, not stored yet.
 *
 * @param definition the agent; an empty provider or model is to be asked for
 * @param problems broken rules and warnings
 * @param taken agents that already have the name
 */
public record AgentImportResult(
    AgentDefinition definition,
    List<AgentProblem> problems,
    List<Taken> taken) {

  /**
   * An agent that has the name.
   *
   * @param scope where its file lives
   * @param revision revision to replace it with
   */
  public record Taken(WorkflowScope scope, String revision) {
  }
}
