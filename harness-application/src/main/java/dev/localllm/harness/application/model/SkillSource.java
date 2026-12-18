package dev.localllm.harness.application.model;

/**
 * Where a skill comes from.
 */
public enum SkillSource {
  /** {@code <HARNESS_HOME>/skills}: every session and chat. */
  GLOBAL,
  /** {@code <project>/.harness/skills}: sessions of this project; wins over a global skill. */
  PROJECT
}
