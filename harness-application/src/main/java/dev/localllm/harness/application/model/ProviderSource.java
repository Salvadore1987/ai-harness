package dev.localllm.harness.application.model;

/**
 * Where the configuration of a provider comes from.
 */
public enum ProviderSource {
  /** Added by the user in the harness and stored by it; can be changed and removed. */
  STORED,
  /**
   * Built from environment variables and module properties, such as {@code ANTHROPIC_API_KEY};
   * read-only. A stored provider with the same id takes its place.
   */
  ENVIRONMENT
}
