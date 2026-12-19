package dev.localllm.harness.application.model;

/**
 * What values a {@link ProviderOption} takes.
 */
public enum ProviderOptionType {
  /** Any text without line breaks, such as a path. */
  TEXT,
  /** One of the {@link ProviderOption#choices()}. */
  CHOICE,
  /** A whole number greater than zero. */
  POSITIVE_INTEGER
}
