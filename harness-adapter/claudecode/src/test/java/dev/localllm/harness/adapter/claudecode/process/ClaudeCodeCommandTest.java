package dev.localllm.harness.adapter.claudecode.process;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.application.model.PromptMode;

import static org.assertj.core.api.Assertions.assertThat;

class ClaudeCodeCommandTest {

  private static final Path CLAUDE = Path.of("/usr/local/bin/claude");
  private static final Path PROMPT = Path.of("/tmp/x/system-prompt.md");
  private static final Path MCP = Path.of("/tmp/x/mcp.json");

  @Test
  void arguments_AgentSubscription_IsolatesAndAllowsOnlyHarnessTools() {
    // Arrange
    LaunchSpec spec = spec(ClaudeCodeAuth.SUBSCRIPTION, PromptMode.AGENT, false, "medium", 30);

    // Act
    List<String> command = ClaudeCodeCommand.arguments(spec, PROMPT, MCP);

    // Assert
    assertThat(command).containsExactly(CLAUDE.toString(), "-p",
        "--input-format", "stream-json", "--output-format", "stream-json", "--verbose",
        "--include-partial-messages", "--tools", "", "--setting-sources", "",
        "--settings", "{\"showThinkingSummaries\":true}", "--strict-mcp-config",
        "--permission-mode", "dontAsk", "--system-prompt-file", PROMPT.toString(),
        "--model", "sonnet", "--mcp-config", MCP.toString(),
        "--allowedTools", "mcp__harness__*", "--max-turns", "30", "--effort", "medium",
        "--session-id", "0195-session");
  }

  @Test
  void arguments_ChatResumedWithApiKey_OneTurnBareAndResume() {
    // Arrange
    LaunchSpec spec = spec(ClaudeCodeAuth.API_KEY, PromptMode.CHAT, true, null, null);

    // Act
    List<String> command = ClaudeCodeCommand.arguments(spec, PROMPT, null);

    // Assert
    assertThat(command).doesNotContain("--mcp-config", "--allowedTools", "--effort")
        .containsSubsequence("--max-turns", "1")
        .containsSubsequence("--resume", "0195-session")
        .endsWith("--bare");
  }

  @Test
  void arguments_ChatWithTools_AllowsThemAndDoesNotLimitTheTurns() {
    // Arrange
    LaunchSpec spec = spec(ClaudeCodeAuth.SUBSCRIPTION, PromptMode.CHAT, false, null, null);

    // Act
    List<String> command = ClaudeCodeCommand.arguments(spec, PROMPT, MCP);

    // Assert
    assertThat(command).containsSubsequence("--mcp-config", MCP.toString(),
        "--allowedTools", "mcp__harness__*").doesNotContain("--max-turns");
  }

  @Test
  void environment_Subscription_RemovesTheApiKey() {
    // Arrange
    Map<String, String> environment = new HashMap<>(Map.of("ANTHROPIC_API_KEY", "sk-env"));

    // Act
    ClaudeCodeCommand.environment(
        spec(ClaudeCodeAuth.SUBSCRIPTION, PromptMode.AGENT, false, null, null), environment);

    // Assert
    assertThat(environment).doesNotContainKey("ANTHROPIC_API_KEY");
  }

  @Test
  void environment_ApiKey_SetsTheStoredKey() {
    // Arrange
    Map<String, String> environment = new HashMap<>(Map.of("ANTHROPIC_API_KEY", "sk-env"));

    // Act
    ClaudeCodeCommand.environment(
        spec(ClaudeCodeAuth.API_KEY, PromptMode.AGENT, false, null, null), environment);

    // Assert
    assertThat(environment).containsEntry("ANTHROPIC_API_KEY", "sk-stored");
  }

  @Test
  void toString_Always_HidesKeyAndToken() {
    // Arrange
    LaunchSpec spec = spec(ClaudeCodeAuth.API_KEY, PromptMode.AGENT, false, null, null);

    // Act
    String text = spec + " " + spec.settings();

    // Assert
    assertThat(text).doesNotContain("sk-stored", "secret-token");
  }

  private static LaunchSpec spec(ClaudeCodeAuth auth, PromptMode mode, boolean resume,
      String effort, Integer maxTurns) {
    ClaudeCodeSettings settings = new ClaudeCodeSettings(CLAUDE, auth,
        auth == ClaudeCodeAuth.API_KEY ? "sk-stored" : null, effort, maxTurns,
        Duration.ofSeconds(30), Map.of());
    return new LaunchSpec(settings, "sonnet", mode, Path.of("/work"), "prompt",
        "{\"headers\":{\"Authorization\":\"Bearer secret-token\"}}", "0195-session", resume);
  }
}
