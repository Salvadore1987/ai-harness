package dev.localllm.harness.infrastructure.out.mcp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.infrastructure.TestTerminals;

import static org.assertj.core.api.Assertions.assertThat;

class McpStartupReporterTest {

  private final TestTerminals.Captured terminal = TestTerminals.dumb();
  private final McpStartupReporter reporter = new McpStartupReporter(terminal.terminal());
  private final Recording listener = new Recording();

  @Test
  void flush_WithoutListener_PrintsFailuresAndProblems() {
    // Arrange
    reporter.connecting("fs");
    reporter.failed("fs", new IOException("npx: not found"));
    reporter.problem("mcp.json: нет объекта mcpServers");

    // Act
    reporter.flush();

    // Assert
    assertThat(terminal.plainText())
        .contains("MCP-сервер «fs» недоступен: npx: not found", "нет объекта mcpServers");
  }

  @Test
  void attach_AfterEvents_ReplaysLatestStatesAndProblemsOnly() {
    // Arrange
    reporter.problem("mcp.json: нет объекта mcpServers");
    reporter.connecting("fs");
    reporter.connected("fs", 3);
    reporter.connecting("git");
    reporter.failed("git", new IOException("refused"));

    // Act
    reporter.attach(listener);
    reporter.flush();

    // Assert
    assertThat(listener.statuses).containsExactly(
        new McpServerStatus("fs", McpServerState.CONNECTED, 3, null),
        new McpServerStatus("git", McpServerState.FAILED, null, "refused"));
    assertThat(listener.problems).containsExactly("mcp.json: нет объекта mcpServers");
    assertThat(terminal.plainText()).isEmpty();
  }

  @Test
  void events_AfterAttach_GoToListenerNotTerminal() {
    // Arrange
    reporter.attach(listener);

    // Act
    reporter.connecting("fs");
    reporter.failed("fs", new IOException("refused"));
    reporter.problem("плохой сервер");
    reporter.flush();

    // Assert
    assertThat(listener.statuses).extracting(McpServerStatus::state)
        .containsExactly(McpServerState.CONNECTING, McpServerState.FAILED);
    assertThat(listener.problems).containsExactly("плохой сервер");
    assertThat(terminal.plainText()).isEmpty();
  }

  private static final class Recording implements McpStatusListener {

    private final List<McpServerStatus> statuses = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    @Override
    public void onStatus(McpServerStatus status) {
      statuses.add(status);
    }

    @Override
    public void onProblem(String message) {
      problems.add(message);
    }
  }
}
