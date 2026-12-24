package dev.localllm.harness.infrastructure.out.console;

import java.io.PrintStream;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.TokenUsage;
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

  private static final AttributedStyle NODE_STYLE = LabelledLines.FAINT_STYLE;
  private static final AttributedStyle ERROR_STYLE = LabelledLines.ERROR_STYLE;
  private static final AttributedStyle DONE_STYLE = AttributedStyle.BOLD;

  private final LabelledLines lines;
  private final WorkflowOutputPort log;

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
    this.lines = new LabelledLines(terminal, terminal.writer(), diagnostics);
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
    lines.end(node);
    NodeState state = run.node(node);
    WorkflowNode definition = run.definitionOf(node);
    switch (state.status()) {
      case RUNNING -> println(styled("▶ " + node + " · " + worker(run, definition)
          + (state.visits() > 1 ? " · посещение " + state.visits() : ""),
          DONE_STYLE));
      case COMPLETED -> println(styled("✓ " + node + " → " + state.outcome(), DONE_STYLE)
          + styled(details(state), NODE_STYLE));
      case FAILED -> {
        List<String> failure = NodeFailureText.lines(run, node);
        println(styled("✗ " + node + ": " + failure.getFirst(), ERROR_STYLE));
        failure.stream().skip(1).forEach(line -> println(styled("  " + line, NODE_STYLE)));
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
      case THINKING -> lines.thinking(node);
      case CONTENT -> lines.write(node, String.valueOf(event.text()));
      case TOOL_CALL -> {
        if (event.call() != null) {
          lines.call(node, event.call());
        }
      }
      case TOOL_RESULT -> {
        if (event.result() != null) {
          lines.result(node, event.result());
        }
      }
      // onRunChanged prints the failure with its explanation.
      case FAILURE -> lines.endLine(node);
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

  private String styled(String text, AttributedStyle style) {
    return lines.styled(text, style);
  }

  private void println(String line) {
    lines.println(line);
  }
}
