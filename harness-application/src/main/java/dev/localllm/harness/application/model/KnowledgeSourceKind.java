package dev.localllm.harness.application.model;

/**
 * What a knowledge source points at.
 */
public enum KnowledgeSourceKind {
  /** A folder walked recursively. */
  FOLDER,
  /** A single file. */
  FILE,
  /** A saved session: its questions and answers. */
  SESSION
}
