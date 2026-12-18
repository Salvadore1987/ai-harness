package dev.localllm.harness.application.model;

/**
 * What the model did to the memory.
 */
public enum MemoryChangeAction {
  /** An entry was saved. */
  SAVED,
  /** An entry was removed. */
  FORGOTTEN
}
