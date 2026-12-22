package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.util.Map;

/**
 * One visit of an agent node by a workflow run.
 *
 * @param sessionId session of the visit, a new one every time; it is not stored
 * @param workingDirectory directory of the run
 * @param node the agent node of a valid workflow
 * @param values input of the run and the last answers of its nodes, by template name
 */
public record NodeVisit(
    SessionId sessionId,
    Path workingDirectory,
    WorkflowNode node,
    Map<String, String> values) {

  /**
   * Makes the values immutable.
   */
  public NodeVisit {
    values = Map.copyOf(values);
  }
}
