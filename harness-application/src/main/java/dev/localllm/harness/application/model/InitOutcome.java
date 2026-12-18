package dev.localllm.harness.application.model;

/**
 * What {@code /init} did.
 */
public enum InitOutcome {
  /** The model studied the project and wrote or extended {@code INIT.md} in an agent turn. */
  AGENT_TURN,
  /** The model cannot call tools, so a template with empty sections was created. */
  TEMPLATE_CREATED,
  /** The model cannot call tools and the file already exists, so it was left as it is. */
  FILE_KEPT
}
