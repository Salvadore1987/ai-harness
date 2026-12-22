package dev.localllm.harness.application.model;

/**
 * State of a node in a workflow run.
 */
public enum NodeStatus {
  /** The agent is working. */
  RUNNING,
  /** The node waits for a decision of the user. */
  WAITING,
  /** The last visit ended with an outcome. */
  COMPLETED,
  /** The last visit failed, or a visit over the limit was refused. */
  FAILED,
  /** The user cancelled the last visit. */
  CANCELLED
}
