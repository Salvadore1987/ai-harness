package dev.localllm.harness.application.model;

/**
 * File formats a knowledge collection is exported to.
 */
public enum KnowledgeExportFormat {
  /** ZIP with a manifest, the chunks, a NumPy matrix and a README; can be imported back. */
  BUNDLE(".harness-kb.zip"),
  /** One JSON line per chunk with its vector inside, for the loaders of other systems. */
  JSONL(".jsonl");

  private final String extension;

  KnowledgeExportFormat(String extension) {
    this.extension = extension;
  }

  /**
   * Ending of a generated file name.
   *
   * @return extension with its dot
   */
  public String extension() {
    return extension;
  }
}
