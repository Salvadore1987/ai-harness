package dev.localllm.harness.application.model;

/**
 * Who sees a knowledge collection, as with the long-term memory.
 */
public enum KnowledgeScope {
  /** Every chat and every project session. */
  GLOBAL,
  /** Only sessions of one project. */
  PROJECT
}
