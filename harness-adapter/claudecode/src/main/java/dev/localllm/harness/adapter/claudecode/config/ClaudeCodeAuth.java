package dev.localllm.harness.adapter.claudecode.config;

/**
 * How the {@code claude} process signs in.
 */
public enum ClaudeCodeAuth {
  /**
   * The subscription of the user, after {@code claude /login}; {@code ANTHROPIC_API_KEY} is
   * removed from the environment of the process, since it would take precedence. Personal use of
   * the own, unmodified {@code claude} only.
   */
  SUBSCRIPTION,
  /** An API key from the secret store, passed in {@code ANTHROPIC_API_KEY}; adds {@code --bare}. */
  API_KEY
}
