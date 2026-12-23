package dev.localllm.harness.infrastructure.out.console;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.out.WorkflowOutputPort;
import dev.localllm.harness.infrastructure.out.workflow.LogWorkflowOutputAdapter;

/**
 * Prints a running workflow to the terminal in whole lines that start with the id of their node:
 * the start and the end of every visit, the answers, the tool calls and the first lines of their
 * results. Reasoning is only announced. On a non-interactive terminal all of it goes to stderr,
 * so that stdout keeps only the result of the run. The states are also logged.
 */
@Component
public class ConsoleWorkflowOutputAdapter implements WorkflowOutputPort {

  private static final AttributedStyle NODE_STYLE = AttributedStyle.DEFAULT.faint();
  private static final AttributedStyle TOOL_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);
  private static final AttributedStyle DONE_STYLE = AttributedStyle.BOLD;
  private static final AttributedStyle ERROR_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);

  private final Terminal terminal;
  private final PrintWriter diagnostics;
  private final WorkflowOutputPort log;
  private final ToolCallFormatter formatter = new ToolCallFormatter();
  private final Map<String, StringBuilder> partialLines = new HashMap<>();
  private final Set<String> thinking = new HashSet<>();

  /**
   * Creates the adapter.
   *
   * @param terminal terminal to print to
   * @param log writes the states to the log
   */
  @Autowired
  public ConsoleWorkflowOutputAdapter(Terminal terminal, LogWorkflowOutputAdapter log) {
    this(terminal, System.err, log);
  }

  ConsoleWorkflowOutputAdapter(Terminal terminal, PrintStream diagnostics,
      WorkflowOutputPort log) {
    this.terminal = terminal;
    this.diagnostics = new PrintWriter(diagnostics, true, StandardCharsets.UTF_8);
    this.log = log;
  }

  private static String worker(WorkflowRun run, WorkflowNode node) {
    AgentDefinition agent = run.agentOf(node);
    return agent == null ? node.provider() + "/" + node.model()
        : "агент " + agent.name() + " · " + agent.provider() + "/" + agent.model();
  }

  @Override
  public synchronized void onRunChanged(WorkflowRun run, @Nullable String node) {
    log.onRunChanged(run, node);
    if (node == null) {
      return;
    }
    endLine(node);
    thinking.remove(node);
    NodeState state = run.node(node);
    WorkflowNode definition = run.definitionOf(node);
    switch (state.status()) {
      case RUNNING -> println(styled("▶ " + node + " · " + worker(run, definition)
          + (state.visits() > 1 ? " · посещение " + state.visits() : ""),
          DONE_STYLE));
      case COMPLETED -> println(styled("✓ " + node + " → " + state.outcome(), DONE_STYLE)
          + styled(details(state), NODE_STYLE));
      case FAILED -> {
        List<String> lines = NodeFailureText.lines(run, node);
        println(styled("✗ " + node + ": " + lines.getFirst(), ERROR_STYLE));
        lines.stream().skip(1).forEach(line -> println(styled("  " + line, NODE_STYLE)));
      }
      case CANCELLED -> println(styled("⏹ " + node + " остановлен", ERROR_STYLE));
      case WAITING -> {
        // The command asks the question.
      }
    }
  }

  @Override
  public synchronized void onNodeEvent(WorkflowRunId id, NodeEvent event) {
    String node = event.node();
    switch (event.kind()) {
      case THINKING -> {
        if (thinking.add(node)) {
          endLine(node);
          println(prefix(node) + styled("✻ размышляет…", NODE_STYLE));
        }
      }
      case CONTENT -> write(node, String.valueOf(event.text()));
      case TOOL_CALL -> {
        endLine(node);
        ToolCall call = event.call();
        if (call != null) {
          println(prefix(node) + styled("⏺ ", TOOL_STYLE) + formatter.call(call));
        }
      }
      case TOOL_RESULT -> {
        ToolResult result = event.result();
        if (result != null) {
          printResult(node, result);
        }
      }
      // onRunChanged prints the failure with its explanation.
      case FAILURE -> endLine(node);
    }
  }

  private void printResult(String node, ToolResult result) {
    List<String> lines = formatter.outputLines(result, false);
    for (int i = 0; i < lines.size(); i++) {
      println(prefix(node) + (i == 0 ? "  ⎿ " : "    ")
          + styled(lines.get(i), result.error() ? ERROR_STYLE : NODE_STYLE));
    }
  }

  /** Prints the complete lines of a fragment and keeps the rest until its line ends. */
  private void write(String node, String fragment) {
    StringBuilder line = partialLines.computeIfAbsent(node, key -> new StringBuilder());
    line.append(fragment);
    int end = line.indexOf("\n");
    while (end >= 0) {
      println(prefix(node) + line.substring(0, end));
      line.delete(0, end + 1);
      end = line.indexOf("\n");
    }
  }

  private void endLine(String node) {
    StringBuilder line = partialLines.remove(node);
    if (line != null && !line.isEmpty()) {
      println(prefix(node) + line);
    }
  }

  private static String details(NodeState state) {
    StringBuilder text = new StringBuilder();
    Duration elapsed = state.elapsed();
    if (elapsed != null) {
      text.append(String.format(Locale.ROOT, " · %.1f с", elapsed.toMillis() / 1000.0));
    }
    TokenUsage usage = state.usage();
    if (usage != null && usage.completionTokens() > 0) {
      text.append(" · промпт ").append(usage.promptTokens()).append(" ток. · ответ ")
          .append(usage.completionTokens()).append(" ток.");
    }
    String answer = state.answer();
    if (state.question() != null && answer != null && !answer.isBlank()) {
      text.append(" · ").append(answer.replace('\n', ' '));
    }
    return text.toString();
  }

  private String prefix(String node) {
    return styled("[" + node + "] ", NODE_STYLE);
  }

  private String styled(String text, AttributedStyle style) {
    return interactive() ? new AttributedString(text, style).toAnsi(terminal) : text;
  }

  private void println(String line) {
    PrintWriter writer = interactive() ? terminal.writer() : diagnostics;
    writer.println(line);
    writer.flush();
  }

  private boolean interactive() {
    String type = terminal.getType();
    return !Terminal.TYPE_DUMB.equals(type) && !Terminal.TYPE_DUMB_COLOR.equals(type);
  }
}
