package dev.localllm.harness.adapter.claudecode.config;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Settings of one Claude Code provider instance.
 *
 * @param executable the {@code claude} program
 * @param auth how the process signs in
 * @param apiKey key for {@link ClaudeCodeAuth#API_KEY}; {@code null} for the subscription
 * @param effort value of {@code --effort}, such as {@code medium}; {@code null} for the default
 * @param maxTurns value of {@code --max-turns} of agent turns; {@code null} for no limit
 * @param startupTimeout how long the process may take to connect the harness tools
 * @param environment variables added to the environment of the process, such as
 *     {@code ANTHROPIC_BASE_URL} of a provider with its own address
 */
public record ClaudeCodeSettings(
    Path executable,
    ClaudeCodeAuth auth,
    @Nullable String apiKey,
    @Nullable String effort,
    @Nullable Integer maxTurns,
    Duration startupTimeout,
    Map<String, String> environment) {

  /**
   * Makes the environment immutable.
   *
   * @param executable the program
   * @param auth sign-in mode
   * @param apiKey key of {@code api-key}
   * @param effort value of {@code --effort}
   * @param maxTurns value of {@code --max-turns}
   * @param startupTimeout time to connect the harness tools
   * @param environment added variables
   */
  public ClaudeCodeSettings {
    environment = Map.copyOf(environment);
  }

  @Override
  public String toString() {
    // The key stays out of logs and messages.
    return "ClaudeCodeSettings[executable=" + executable + ", auth=" + auth + ", effort=" + effort
        + ", maxTurns=" + maxTurns + ", startupTimeout=" + startupTimeout + ", environment="
        + environment.keySet() + "]";
  }
}
