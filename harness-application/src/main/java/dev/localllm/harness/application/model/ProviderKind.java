package dev.localllm.harness.application.model;

/**
 * Protocol an LLM provider speaks; each kind is served by one provider module, so the set is
 * fixed when the harness is built, while providers of a kind are configured at runtime.
 */
public enum ProviderKind {
  /** Local models served by Ollama. */
  OLLAMA,
  /** Claude models of the Anthropic Messages API. */
  ANTHROPIC
}
