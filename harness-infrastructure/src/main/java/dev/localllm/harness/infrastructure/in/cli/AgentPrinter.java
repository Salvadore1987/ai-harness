package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.List;
import java.util.Objects;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.in.cli.TextTable.Column;
import dev.localllm.harness.infrastructure.in.shared.AgentProblemTexts;

/**
 * Prints agents and their problems.
 */
@Component
public class AgentPrinter {

  private static final int MAX_TEXT = 80;

  private final Terminal terminal;

  /**
   * Creates the printer.
   *
   * @param terminal terminal to print to
   */
  public AgentPrinter(Terminal terminal) {
    this.terminal = terminal;
  }

  /**
   * Prints the agents a directory sees, or where to put them.
   *
   * @param agents the agents
   */
  public void printTable(List<AgentSummaryResult> agents) {
    if (agents.isEmpty()) {
      println("Агентов нет: файлы <имя>.md лежат в ~/.harness/agents и в .harness/agents "
          + "проекта. Создать: harness agents add <имя>");
      return;
    }
    TextTable table = new TextTable(List.of(Column.left("ИМЯ"), Column.left("ОБЛАСТЬ"),
        Column.right("ПРОБЛЕМ"), Column.left("ОПИСАНИЕ"), Column.left("ФАЙЛ")));
    for (AgentSummaryResult agent : agents) {
      String error = agent.error();
      table.addRow(agent.name(),
          scope(agent.scope()) + (agent.overridden() ? ", перекрыт" : ""),
          error == null ? String.valueOf(agent.problems()) : "—",
          shorten(error == null ? Objects.requireNonNullElse(agent.description(), "")
              : "файл не читается: " + error),
          agent.file().toString());
    }
    table.lines().forEach(terminal.writer()::println);
    terminal.writer().flush();
  }

  /**
   * Prints whether an agent can be used and what is wrong with it.
   *
   * @param name agent name
   * @param scope where its file lives
   * @param error why the file cannot be read, {@code null} if it can
   * @param problems broken rules and warnings
   * @return whether the agent can be used
   */
  public boolean printProblems(String name, WorkflowScope scope, @Nullable String error,
      List<AgentProblem> problems) {
    boolean usable = error == null && problems.stream().noneMatch(AgentProblem::blocking);
    PrintWriter writer = terminal.writer();
    writer.println((usable ? "✓ " : "✗ ") + name + " (" + scope(scope) + ")"
        + (usable ? ": ошибок нет" : error == null ? ":" : ": файл не читается: " + error));
    problems.forEach(problem -> writer.println(
        (problem.blocking() ? "  • " : "  ⚠ ") + AgentProblemTexts.describe(problem)));
    writer.flush();
    return usable;
  }

  /**
   * Prints a line.
   *
   * @param text the line
   */
  public void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }

  /**
   * Names a scope for people.
   *
   * @param scope the scope
   * @return its name
   */
  public static String scope(WorkflowScope scope) {
    return scope == WorkflowScope.GLOBAL ? "общий" : "проекта";
  }

  private static String shorten(String text) {
    String line = text.replaceAll("\\s+", " ");
    return line.length() > MAX_TEXT ? line.substring(0, MAX_TEXT - 1) + "…" : line;
  }
}
