package dev.localllm.harness.adapter.claudecode.process;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.application.model.PromptMode;

/**
 * Command line and environment of a {@code claude} process (ADR-013, п. 2, 6, 7).
 *
 * <p>Both sign-in modes isolate the process from the settings of the user's Claude Code:
 * {@code --setting-sources ""}, {@code --strict-mcp-config}, {@code --tools ""} and the system
 * prompt of the harness. {@code api-key} adds {@code --bare}.
 */
final class ClaudeCodeCommand {

  /** Variable that takes precedence over the subscription sign-in. */
  static final String API_KEY_VARIABLE = "ANTHROPIC_API_KEY";

  private static final String SETTINGS = "{\"showThinkingSummaries\":true}";
  private static final String HARNESS_TOOLS = "mcp__harness__*";

  private ClaudeCodeCommand() {
  }

  /**
   * Builds the arguments.
   *
   * @param spec the process
   * @param systemPromptFile file with the system prompt
   * @param mcpConfigFile file with the MCP configuration, {@code null} without tools
   * @return program and arguments
   */
  static List<String> arguments(LaunchSpec spec, Path systemPromptFile,
      @Nullable Path mcpConfigFile) {
    List<String> command = new ArrayList<>(List.of(
        spec.settings().executable().toString(), "-p",
        "--input-format", "stream-json",
        "--output-format", "stream-json",
        "--verbose",
        "--include-partial-messages",
        "--tools", "",
        "--setting-sources", "",
        "--settings", SETTINGS,
        "--strict-mcp-config",
        "--permission-mode", "dontAsk",
        "--system-prompt-file", systemPromptFile.toString(),
        "--model", spec.model()));
    if (spec.mode() == PromptMode.AGENT && mcpConfigFile != null) {
      command.addAll(List.of("--mcp-config", mcpConfigFile.toString(),
          "--allowedTools", HARNESS_TOOLS));
      Integer maxTurns = spec.settings().maxTurns();
      if (maxTurns != null) {
        command.addAll(List.of("--max-turns", maxTurns.toString()));
      }
    } else {
      command.addAll(List.of("--max-turns", "1"));
    }
    String effort = spec.settings().effort();
    if (effort != null && !effort.isBlank()) {
      command.addAll(List.of("--effort", effort));
    }
    command.addAll(List.of(spec.resume() ? "--resume" : "--session-id", spec.sessionId()));
    if (spec.settings().auth() == ClaudeCodeAuth.API_KEY) {
      command.add("--bare");
    }
    return command;
  }

  /**
   * Adjusts the inherited environment to the sign-in mode and adds the variables of the provider:
   * the subscription removes the API key, {@code api-key} sets it. The key never goes into the
   * arguments, which {@code ps} shows.
   *
   * @param spec the process
   * @param environment environment of the process builder, changed in place
   */
  static void environment(LaunchSpec spec, Map<String, String> environment) {
    environment.putAll(spec.settings().environment());
    environment.remove(API_KEY_VARIABLE);
    String key = spec.settings().apiKey();
    if (spec.settings().auth() == ClaudeCodeAuth.API_KEY && key != null) {
      environment.put(API_KEY_VARIABLE, key);
    }
  }
}
