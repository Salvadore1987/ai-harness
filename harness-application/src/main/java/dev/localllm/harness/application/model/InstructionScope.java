package dev.localllm.harness.application.model;

/**
 * Where a rules file applies.
 */
public enum InstructionScope {
  /** {@code <harness home>/INIT.md}: every session and chat. */
  GLOBAL,
  /** {@code INIT.md} in the project directory: sessions of that project. */
  PROJECT
}
