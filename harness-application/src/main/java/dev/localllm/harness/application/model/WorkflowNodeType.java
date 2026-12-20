package dev.localllm.harness.application.model;

/**
 * What a workflow node does.
 */
public enum WorkflowNodeType {
  /** A model with its own prompt and tools works on the task. */
  AGENT,
  /** The user picks the outcome. */
  DECISION,
  /** Waits for every parallel branch. */
  JOIN
}
