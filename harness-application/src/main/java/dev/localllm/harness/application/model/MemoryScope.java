package dev.localllm.harness.application.model;

/**
 * Who sees a memory entry.
 */
public enum MemoryScope {
  /** Every chat and every project session: facts about the user. */
  GLOBAL,
  /** Only sessions of one project: agreements about that project. */
  PROJECT
}
