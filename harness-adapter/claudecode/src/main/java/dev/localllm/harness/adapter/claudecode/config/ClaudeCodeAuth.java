package dev.localllm.harness.adapter.claudecode.config;

import org.jspecify.annotations.Nullable;

/**
 * How the {@code claude} process signs in.
 */
public enum ClaudeCodeAuth {
  /**
   * The subscription of the user, after {@code claude /login}; {@code ANTHROPIC_API_KEY} is
   * removed from the environment of the process, since it would take precedence. Personal use of
   * the own, unmodified {@code claude} only.
   */
  SUBSCRIPTION("subscription"),
  /** An API key from the secret store, passed in {@code ANTHROPIC_API_KEY}; adds {@code --bare}. */
  API_KEY("api-key");

  private final String value;

  ClaudeCodeAuth(String value) {
    this.value = value;
  }

  /**
   * Value of the provider option {@code auth}.
   *
   * @return {@code subscription} or {@code api-key}
   */
  public String value() {
    return value;
  }

  /**
   * Reads the provider option {@code auth}.
   *
   * @param value option value; {@code null} for the subscription
   * @return the mode
   * @throws IllegalArgumentException if no mode has this value
   */
  public static ClaudeCodeAuth of(@Nullable String value) {
    if (value == null) {
      return SUBSCRIPTION;
    }
    for (ClaudeCodeAuth auth : values()) {
      if (auth.value.equals(value)) {
        return auth;
      }
    }
    throw new IllegalArgumentException("No Claude Code sign-in mode " + value);
  }
}
