package dev.localllm.harness.infrastructure.out.console;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;

/**
 * Prints the output of workers that may run at the same time, workflow nodes or agents: only
 * whole lines, each after the label of its worker. On a non-interactive terminal everything goes
 * to stderr.
 */
class LabelledLines {

  static final AttributedStyle FAINT_STYLE = AttributedStyle.DEFAULT.faint();
  static final AttributedStyle ERROR_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
  private static final AttributedStyle TOOL_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);

  private final Terminal terminal;
  private final PrintWriter writer;
  private final PrintWriter diagnostics;
  private final ToolCallFormatter formatter = new ToolCallFormatter();
  private final Map<String, StringBuilder> partialLines = new HashMap<>();
  private final Set<String> thinking = new HashSet<>();

  /**
   * Creates the printer.
   *
   * @param terminal tells whether it is interactive
   * @param writer prints to the terminal
   * @param diagnostics replaces a non-interactive terminal
   */
  LabelledLines(Terminal terminal, PrintWriter writer, PrintStream diagnostics) {
    this.terminal = terminal;
    this.writer = writer;
    this.diagnostics = new PrintWriter(diagnostics, true, StandardCharsets.UTF_8);
  }

  /** Tells once per worker that it thinks; the reasoning itself is not printed. */
  synchronized void thinking(String label) {
    if (thinking.add(label)) {
      endLine(label);
      println(prefix(label) + styled("✻ размышляет…", FAINT_STYLE));
    }
  }

  /** Tells that a worker waits until another one has finished changing files. */
  synchronized void waiting(String label, String writing) {
    endLine(label);
    println(prefix(label) + styled("⏸ ждёт записи: " + writing, FAINT_STYLE));
  }

  /** Prints the complete lines of a fragment and keeps the rest until its line ends. */
  synchronized void write(String label, String fragment) {
    StringBuilder line = partialLines.computeIfAbsent(label, key -> new StringBuilder());
    line.append(fragment);
    int end = line.indexOf("\n");
    while (end >= 0) {
      println(prefix(label) + line.substring(0, end));
      line.delete(0, end + 1);
      end = line.indexOf("\n");
    }
  }

  synchronized void call(String label, ToolCall call) {
    endLine(label);
    if (interactive()) {
      println(ConsoleText.fit(new AttributedStringBuilder()
          .append("[" + label + "] ", FAINT_STYLE).append("⏺ ", TOOL_STYLE)
          .append(ToolTitle.of(call)).toAttributedString(), ConsoleText.width(terminal) - 1)
          .toAnsi(terminal));
    } else {
      println(prefix(label) + "⏺ " + formatter.call(call));
    }
  }

  synchronized void result(String label, ToolResult result) {
    List<String> lines = formatter.outputLines(result, false);
    for (int i = 0; i < lines.size(); i++) {
      println(prefix(label) + (i == 0 ? "  ⎿ " : "    ")
          + styled(lines.get(i), result.error() ? ERROR_STYLE : FAINT_STYLE));
    }
  }

  /** Prints the line a worker has not ended. */
  synchronized void endLine(String label) {
    StringBuilder line = partialLines.remove(label);
    if (line != null && !line.isEmpty()) {
      println(prefix(label) + line);
    }
  }

  /** Ends the work of a worker, which may start again later. */
  synchronized void end(String label) {
    endLine(label);
    thinking.remove(label);
  }

  synchronized void println(String line) {
    PrintWriter target = interactive() ? writer : diagnostics;
    target.println(line);
    target.flush();
  }

  String styled(String text, AttributedStyle style) {
    return interactive() ? new AttributedString(text, style).toAnsi(terminal) : text;
  }

  private String prefix(String label) {
    return styled("[" + label + "] ", FAINT_STYLE);
  }

  private boolean interactive() {
    String type = terminal.getType();
    return !Terminal.TYPE_DUMB.equals(type) && !Terminal.TYPE_DUMB_COLOR.equals(type);
  }
}
