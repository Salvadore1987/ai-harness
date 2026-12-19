package dev.localllm.harness.adapter.claudecode.config;

import java.util.List;

import dev.localllm.harness.application.model.ProviderOption;
import dev.localllm.harness.application.model.ProviderOptionChoice;
import dev.localllm.harness.application.model.ProviderOptionType;

/**
 * Options of a Claude Code provider, kept by the harness with the rest of its configuration.
 */
public final class ClaudeCodeOptions {

  /** Path to {@code claude}; unset to look it up in {@code PATH} and the login shell. */
  public static final String EXECUTABLE = "executable";

  /** Sign-in mode: {@code subscription} or {@code api-key}. */
  public static final String AUTH = "auth";

  /** Value of {@code --effort}; unset for the default of Claude Code. */
  public static final String EFFORT = "effort";

  /** Value of {@code --max-turns} of agent turns; unset for no limit. */
  public static final String MAX_TURNS = "maxTurns";

  /** Values {@code claude --effort} takes. */
  public static final List<String> EFFORTS = List.of("low", "medium", "high", "xhigh", "max");

  /** The options in the order they are offered. */
  public static final List<ProviderOption> ALL = List.of(
      ProviderOption.of(EXECUTABLE, ProviderOptionType.TEXT),
      new ProviderOption(AUTH, ProviderOptionType.CHOICE, List.of(
          new ProviderOptionChoice(ClaudeCodeAuth.SUBSCRIPTION.value(), false),
          new ProviderOptionChoice(ClaudeCodeAuth.API_KEY.value(), true)),
          ClaudeCodeAuth.SUBSCRIPTION.value()),
      new ProviderOption(EFFORT, ProviderOptionType.CHOICE,
          EFFORTS.stream().map(effort -> new ProviderOptionChoice(effort, false)).toList(), null),
      ProviderOption.of(MAX_TURNS, ProviderOptionType.POSITIVE_INTEGER));

  private ClaudeCodeOptions() {
  }
}
