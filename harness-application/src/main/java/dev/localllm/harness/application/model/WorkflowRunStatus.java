package dev.localllm.harness.application.model;

/**
 * State of a workflow run.
 */
public enum WorkflowRunStatus {
  /** Nodes are running. */
  RUNNING,
  /** The run waits for a decision of the user. */
  WAITING,
  /** The run has reached its end. */
  COMPLETED,
  /** A node failed or may not be visited again. */
  FAILED,
  /** The user cancelled the run. */
  CANCELLED,
  /** The process ended while nodes were running. */
  INTERRUPTED
}
