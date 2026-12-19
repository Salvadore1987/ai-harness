package dev.localllm.harness.adapter.claudecode.process;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.application.model.PromptMode;

/**
 * Everything one {@code claude} process is started with.
 *
 * @param settings settings of the provider instance
 * @param model model alias or id
 * @param mode {@code agent} with the harness tools, {@code chat} without tools and one turn
 * @param workingDirectory directory of the process
 * @param systemPrompt system prompt of the harness, written to a private file
 * @param mcpConfig content of the {@code --mcp-config} file; {@code null} without tools
 * @param sessionId Claude Code session
 * @param resume whether the session exists and is continued with {@code --resume}
 */
public record LaunchSpec(
    ClaudeCodeSettings settings,
    String model,
    PromptMode mode,
    Path workingDirectory,
    String systemPrompt,
    @Nullable String mcpConfig,
    String sessionId,
    boolean resume) {

  @Override
  public String toString() {
    // The MCP configuration carries the token.
    return "LaunchSpec[model=" + model + ", mode=" + mode + ", workingDirectory="
        + workingDirectory + ", sessionId=" + sessionId + ", resume=" + resume + "]";
  }
}
