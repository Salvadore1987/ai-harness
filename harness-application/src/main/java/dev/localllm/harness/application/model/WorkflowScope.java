package dev.localllm.harness.application.model;

/**
 * Where a workflow file lives.
 */
public enum WorkflowScope {
  /** The harness home: every project sees it. */
  GLOBAL,
  /** The {@code .harness} folder of one project. */
  PROJECT
}
